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

import org.fairdatatrain.trainhandler.config.properties.DiscoveryProperties;
import org.fairdatatrain.trainhandler.data.model.Station;
import org.fairdatatrain.trainhandler.data.model.Train;
import org.fairdatatrain.trainhandler.data.repository.StationRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * The BEAT-COVID arrangement in miniature: two stations holding cytokine
 * measurements and one holding only demographics, where all three share the
 * generic "has value" property.
 */
class StationDiscoveryServiceTest {

    private static final String SIO = "http://semanticscience.org/resource/";
    private static final String OBO = "http://purl.obolibrary.org/obo/";

    // Discriminating: only the cytokine labs hold these.
    private static final String TRAIT_CLASS = SIO + "SIO_010043";
    private static final String HAS_OUTPUT = SIO + "SIO_000229";
    // Generic: every station declares it.
    private static final String HAS_VALUE = SIO + "SIO_000300";
    // Discriminating the other way: only the registry holds these.
    private static final String WARD_CLASS = OBO + "NCIT_C21541";
    private static final String LOCATED_IN = OBO + "RO_0001025";

    private StationRepository stationRepository;
    private DiscoveryProperties properties;
    private StationDiscoveryService service;

    @BeforeEach
    void setUp() {
        stationRepository = mock(StationRepository.class);
        properties = new DiscoveryProperties();
        service = new StationDiscoveryService(
                properties, stationRepository, new SparqlTermExtractor());
    }

    private Station station(String title, String classes, String properties) {
        return Station.builder()
                .uuid(UUID.randomUUID())
                .uri("http://" + title + "/trains")
                .title(title)
                .keywords("")
                .vocabularyClasses(classes)
                .vocabularyProperties(properties)
                .softDeleted(false)
                .build();
    }

    private void givenTheThreeStations() {
        when(stationRepository.findAll()).thenReturn(List.of(
                station("cyto-a", TRAIT_CLASS, String.join("\n", HAS_OUTPUT, HAS_VALUE)),
                station("cyto-b", TRAIT_CLASS, String.join("\n", HAS_OUTPUT, HAS_VALUE)),
                station("demog", WARD_CLASS, String.join("\n", LOCATED_IN, HAS_VALUE))));
    }

    private Train train(String queryClasses, String queryProperties, String keywords) {
        return Train.builder()
                .uuid(UUID.randomUUID())
                .title("test train")
                .keywords(keywords == null ? "" : keywords)
                .queryClasses(queryClasses)
                .queryProperties(queryProperties)
                .build();
    }

    private Map<String, StationMatch> byTitle(List<StationMatch> matches) {
        return matches.stream().collect(
                Collectors.toMap(match -> match.station().getTitle(), Function.identity()));
    }

    @Test
    @DisplayName("a cytokine query selects both labs and excludes the registry")
    void selectsOnlyTheCytokineLabs() {
        givenTheThreeStations();
        final var matches = byTitle(service.discover(
                train(TRAIT_CLASS, String.join("\n", HAS_OUTPUT, HAS_VALUE), null)));

        assertTrue(matches.get("cyto-a").relevant());
        assertTrue(matches.get("cyto-b").relevant());
        assertFalse(matches.get("demog").relevant());
    }

    @Test
    @DisplayName("a shared generic term alone does not make a station relevant")
    void genericTermDoesNotQualify() {
        // This is the case that a plain set intersection gets wrong: the registry
        // declares "has value" and so intersects the query by one term, but that
        // term says nothing about where the query belongs.
        givenTheThreeStations();
        final var demog = byTitle(service.discover(
                train(TRAIT_CLASS, String.join("\n", HAS_OUTPUT, HAS_VALUE), null))).get("demog");

        assertFalse(demog.relevant());
        assertTrue(demog.matchedProperties().contains(HAS_VALUE),
                "the generic term is still reported as matched, for transparency");
        assertEquals(StationMatch.REASON_ONLY_GENERIC_VOCABULARY, demog.reason());
        assertEquals(0.0, demog.score());
    }

    @Test
    @DisplayName("the ward query routes the other way, so matching is not a fixed exclusion")
    void routesInTheOppositeDirection() {
        givenTheThreeStations();
        final var matches = byTitle(service.discover(
                train(WARD_CLASS, LOCATED_IN, null)));

        assertTrue(matches.get("demog").relevant());
        assertFalse(matches.get("cyto-a").relevant());
        assertFalse(matches.get("cyto-b").relevant());
    }

    @Test
    @DisplayName("a station sharing no vocabulary is reported, not omitted")
    void excludedStationsAreStillReturnedWithAReason() {
        givenTheThreeStations();
        final List<StationMatch> matches = service.discover(train(WARD_CLASS, LOCATED_IN, null));

        assertEquals(3, matches.size());
        final var cytoA = byTitle(matches).get("cyto-a");
        assertEquals(StationMatch.REASON_NO_SHARED_VOCABULARY, cytoA.reason());
    }

    @Test
    @DisplayName("relevant stations sort ahead of excluded ones")
    void relevantSortFirst() {
        givenTheThreeStations();
        final List<StationMatch> matches = service.discover(
                train(TRAIT_CLASS, HAS_OUTPUT, null));

        assertTrue(matches.get(0).relevant());
        assertTrue(matches.get(1).relevant());
        assertFalse(matches.get(2).relevant());
    }

    @Test
    @DisplayName("a keyword alone cannot select a station while require-term-match holds")
    void keywordAloneDoesNotQualify() {
        when(stationRepository.findAll()).thenReturn(List.of(
                Station.builder()
                        .uuid(UUID.randomUUID()).uri("http://x/trains").title("labelled-only")
                        .keywords("cytokine").vocabularyClasses(WARD_CLASS)
                        .vocabularyProperties(LOCATED_IN).softDeleted(false).build()));

        final var match = service.discover(
                train(TRAIT_CLASS, HAS_OUTPUT, "cytokine")).get(0);
        assertFalse(match.relevant());
        assertTrue(match.matchedKeywords().contains("cytokine"));
    }

    @Test
    @DisplayName("with require-term-match off, a keyword can select a station")
    void keywordQualifiesWhenAllowed() {
        properties.setRequireTermMatch(false);
        when(stationRepository.findAll()).thenReturn(List.of(
                Station.builder()
                        .uuid(UUID.randomUUID()).uri("http://x/trains").title("labelled-only")
                        .keywords("cytokine").vocabularyClasses(WARD_CLASS)
                        .vocabularyProperties(LOCATED_IN).softDeleted(false).build()));

        final var match = service.discover(
                train(TRAIT_CLASS, HAS_OUTPUT, "cytokine")).get(0);
        assertTrue(match.relevant());
    }

    @Test
    @DisplayName("a station that publishes no dataset description says so")
    void undeclaredContentIsReportedAsUnknown() {
        when(stationRepository.findAll()).thenReturn(List.of(
                station("silent", null, null)));

        final var match = service.discover(train(TRAIT_CLASS, HAS_OUTPUT, null)).get(0);
        assertFalse(match.relevant());
        assertEquals(StationMatch.REASON_NO_DECLARED_VOCABULARY, match.reason());
    }

    @Test
    @DisplayName("a soft-deleted station is not a candidate")
    void skipsSoftDeleted() {
        final Station deleted = station("gone", TRAIT_CLASS, HAS_OUTPUT);
        deleted.setSoftDeleted(true);
        when(stationRepository.findAll()).thenReturn(List.of(deleted));

        assertTrue(service.discover(train(TRAIT_CLASS, HAS_OUTPUT, null)).isEmpty());
    }

    @Test
    @DisplayName("a train with no resolved payload matches nothing rather than everything")
    void unresolvedTrainMatchesNothing() {
        givenTheThreeStations();
        final List<StationMatch> matches = service.discover(train(null, null, null));

        assertEquals(3, matches.size());
        assertTrue(matches.stream().noneMatch(StationMatch::relevant));
    }

    @Test
    @DisplayName("with a single candidate there is nothing to discriminate, so a match counts")
    void singleStationStillMatches() {
        when(stationRepository.findAll()).thenReturn(List.of(
                station("only", TRAIT_CLASS, String.join("\n", HAS_OUTPUT, HAS_VALUE))));

        final var match = service.discover(
                train(TRAIT_CLASS, HAS_VALUE, null)).get(0);
        assertTrue(match.relevant());
    }
}
