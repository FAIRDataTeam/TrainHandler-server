/**
 * The MIT License
 * Copyright © 2022 FAIR Data Team
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy
 * of this software and associated documentation files (the "Software"), to deal
 * in the Software without restriction, including without limitation the rights
 * to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
 * copies of the Software, and to permit persons to whom the Software is
 * furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in
 * all copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
 * AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
 * LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
 * OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN
 * THE SOFTWARE.
 */
package org.fairdatatrain.trainhandler.service.discovery;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.fairdatatrain.trainhandler.config.properties.DiscoveryProperties;
import org.fairdatatrain.trainhandler.data.model.Station;
import org.fairdatatrain.trainhandler.data.model.Train;
import org.fairdatatrain.trainhandler.data.model.TrainType;
import org.fairdatatrain.trainhandler.data.repository.StationRepository;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static java.lang.String.format;

/**
 * Decides which stations a train should visit, from what the directory says each
 * dataset contains.
 *
 * <p>The handler holds no data, so it cannot test a query against anything. What
 * it has is each station's published VoID description — the classes and
 * properties in its dataset — and the vocabulary the train's payload references.
 * A station whose dataset declares none of the query's terms has nothing to
 * contribute, and dispatching to it costs a data controller a review and returns
 * an empty result.
 *
 * <h2>Why terms are weighted rather than counted</h2>
 *
 * <p>Some terms are structural. In the BEAT-COVID model every dataset uses
 * {@code sio:SIO_000300} ("has value") and {@code rdfs:label}, so a plain
 * intersection scores every station at least one and calls all of them relevant.
 * A term's weight is therefore scaled by how few stations declare it — the
 * inverse-document-frequency idea from retrieval, applied to dataset
 * vocabularies. A term declared by every station contributes exactly zero,
 * because it distinguishes nothing.
 *
 * <p>This is a routing decision and never an authorisation one. Selecting a
 * station only means offering it the train; the station's own policy and access
 * control decide whether it runs. Nothing here can widen what a station permits.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class StationDiscoveryService {

    private static final String TERM_SEP = "\n";

    private static final String KEYWORD_SEP = ",";

    private final DiscoveryProperties properties;

    private final StationRepository stationRepository;

    private final SparqlTermExtractor termExtractor;

    /**
     * Ranks every station that could run this train's type, most relevant first,
     * with the excluded ones kept at the end and each carrying its reason.
     */
    public List<StationMatch> discover(Train train) {
        final List<Station> candidates = stationRepository.findAll()
                .stream()
                .filter(station -> !Boolean.TRUE.equals(station.getSoftDeleted()))
                .toList();

        final SparqlTermExtractor.QueryTerms queryTerms = queryTermsOf(train);
        final Set<String> trainKeywords = splitKeywords(train.getKeywords());

        // How many stations declare each term. Computed over the candidate set,
        // so "generic" means generic *here* rather than in some global corpus.
        final Map<String, Integer> declaringStations = new HashMap<>();
        for (final Station station : candidates) {
            for (final String term : declaredTerms(station)) {
                declaringStations.merge(term, 1, Integer::sum);
            }
        }

        final List<StationMatch> matches = new ArrayList<>();
        for (final Station station : candidates) {
            matches.add(evaluate(
                    station, train, queryTerms, trainKeywords,
                    declaringStations, candidates.size()));
        }

        matches.sort(Comparator
                .comparing(StationMatch::relevant).reversed()
                .thenComparing(Comparator.comparingDouble(StationMatch::score).reversed())
                .thenComparing(match -> match.station().getTitle()));

        log.info(format("Discovery for train '%s': %d of %d station(s) relevant",
                train.getTitle(),
                matches.stream().filter(StationMatch::relevant).count(),
                matches.size()));
        return matches;
    }

    /** Just the stations to dispatch to. */
    public List<StationMatch> relevant(Train train) {
        return discover(train).stream().filter(StationMatch::relevant).toList();
    }

    private StationMatch evaluate(
            Station station,
            Train train,
            SparqlTermExtractor.QueryTerms queryTerms,
            Set<String> trainKeywords,
            Map<String, Integer> declaringStations,
            int stationCount
    ) {
        final List<String> matchedKeywords = splitKeywords(station.getKeywords())
                .stream()
                .filter(trainKeywords::contains)
                .toList();

        if (!implementsTrainType(station, train)) {
            return new StationMatch(station, false, 0, List.of(), List.of(),
                    matchedKeywords, StationMatch.REASON_WRONG_TRAIN_TYPE);
        }

        final Set<String> stationClasses = splitTerms(station.getVocabularyClasses());
        final Set<String> stationProperties = splitTerms(station.getVocabularyProperties());
        if (stationClasses.isEmpty() && stationProperties.isEmpty()) {
            return withoutDeclaredContent(station, matchedKeywords);
        }

        final List<String> matchedClasses = queryTerms.classes().stream()
                .filter(stationClasses::contains)
                .sorted()
                .toList();
        final List<String> matchedProperties = queryTerms.properties().stream()
                .filter(stationProperties::contains)
                .sorted()
                .toList();

        // Weight each match by how rare the term is across the candidates.
        double termScore = 0;
        int discriminating = 0;
        for (final String term : concat(matchedClasses, matchedProperties)) {
            final double weight = discrimination(term, declaringStations, stationCount);
            if (weight > 0) {
                discriminating++;
                termScore += properties.getTermWeight() * weight;
            }
        }

        final double score = termScore + properties.getKeywordWeight() * matchedKeywords.size();
        final boolean hasDiscriminatingTerm = discriminating > 0;
        final boolean keywordQualifies =
                !properties.isRequireTermMatch()
                        && matchedKeywords.size() >= properties.getKeywordThreshold();
        final boolean relevant = hasDiscriminatingTerm || keywordQualifies;

        return new StationMatch(station, relevant, score,
                matchedClasses, matchedProperties, matchedKeywords,
                reasonFor(relevant, discriminating, matchedKeywords.size(),
                        !matchedClasses.isEmpty() || !matchedProperties.isEmpty()));
    }

    /**
     * A station whose dataset content is not published. Keywords are the only
     * signal left, so it stays reachable when they are allowed to qualify —
     * a station that predates VoID publication should not become silently
     * invisible.
     */
    private StationMatch withoutDeclaredContent(
            Station station, List<String> matchedKeywords
    ) {
        final double score = properties.getKeywordWeight() * matchedKeywords.size();
        final boolean relevant = !properties.isRequireTermMatch()
                && matchedKeywords.size() >= properties.getKeywordThreshold();
        return new StationMatch(station, relevant, score, List.of(), List.of(),
                matchedKeywords,
                relevant ? "matched on keywords; dataset content is not published"
                        : StationMatch.REASON_NO_DECLARED_VOCABULARY);
    }

    private String reasonFor(
            boolean relevant, int discriminating, int keywords, boolean sharedAnyTerm
    ) {
        if (relevant) {
            return format("matched %d discriminating term(s) and %d keyword(s)",
                    discriminating, keywords);
        }
        if (sharedAnyTerm) {
            return StationMatch.REASON_ONLY_GENERIC_VOCABULARY;
        }
        return StationMatch.REASON_NO_SHARED_VOCABULARY;
    }

    /**
     * How much a shared term says about where a query belongs: 0 when every
     * station declares it, rising as fewer do.
     */
    private double discrimination(
            String term, Map<String, Integer> declaringStations, int stationCount
    ) {
        if (stationCount <= 1) {
            // Nothing to discriminate between; treat any match as informative.
            return 1.0;
        }
        final int declaring = declaringStations.getOrDefault(term, 1);
        if (declaring >= stationCount * properties.getGenericTermRatio()) {
            return 0.0;
        }
        return Math.log((double) stationCount / declaring) / Math.log(stationCount);
    }

    /**
     * The train's referenced vocabulary, from the columns the garage indexer
     * filled in. Falls back to parsing the cached payload, so a train indexed
     * before this feature existed still resolves without a re-index.
     */
    private SparqlTermExtractor.QueryTerms queryTermsOf(Train train) {
        final Set<String> classes = splitTerms(train.getQueryClasses());
        final Set<String> props = splitTerms(train.getQueryProperties());
        if (!classes.isEmpty() || !props.isEmpty()) {
            return new SparqlTermExtractor.QueryTerms(classes, props);
        }
        if (train.getQueryText() != null && !train.getQueryText().isBlank()) {
            return termExtractor.extract(train.getQueryText());
        }
        log.warn(format(
                "Train '%s' has no resolved payload; discovery has nothing to match on",
                train.getTitle()));
        return SparqlTermExtractor.QueryTerms.empty();
    }

    private boolean implementsTrainType(Station station, Train train) {
        if (train.getTypes() == null || train.getTypes().isEmpty()) {
            return true;
        }
        final Set<String> stationTypes = station.getTypes() == null ? Set.of()
                : station.getTypes().stream().map(TrainType::getUri).collect(Collectors.toSet());
        return train.getTypes().stream()
                .map(TrainType::getUri)
                .anyMatch(stationTypes::contains);
    }

    private List<String> concat(List<String> first, List<String> second) {
        final Set<String> merged = new LinkedHashSet<>(first);
        merged.addAll(second);
        return List.copyOf(merged);
    }

    /**
     * Everything a station declares it holds, classes and properties together.
     * Used only to count how many stations declare each term, where the
     * distinction does not matter.
     */
    private Set<String> declaredTerms(Station station) {
        final Set<String> terms = new LinkedHashSet<>(
                splitTerms(station.getVocabularyClasses()));
        terms.addAll(splitTerms(station.getVocabularyProperties()));
        return terms;
    }

    private Set<String> splitTerms(String joined) {
        return split(joined, TERM_SEP, false);
    }

    private Set<String> splitKeywords(String joined) {
        return split(joined, KEYWORD_SEP, true);
    }

    private Set<String> split(String joined, String separator, boolean lowercase) {
        if (joined == null || joined.isBlank()) {
            return Set.of();
        }
        return Arrays.stream(joined.split(separator))
                .map(String::trim)
                .filter(value -> !value.isEmpty())
                .map(value -> lowercase ? value.toLowerCase(Locale.ROOT) : value)
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }
}
