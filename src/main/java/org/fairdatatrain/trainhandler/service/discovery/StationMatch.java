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

import org.fairdatatrain.trainhandler.data.model.Station;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Why one station was or was not selected for a train.
 *
 * <p>Non-matching stations are reported alongside matching ones rather than
 * filtered out. A selection that cannot be inspected is indistinguishable from a
 * bug, and the reason a station was skipped is exactly what a data controller or
 * a reviewer will ask about.
 *
 * @param station         the candidate
 * @param relevant        whether the train should be dispatched here
 * @param score           weighted total; comparable only within one discovery call
 * @param matchedClasses  query classes this dataset declares
 * @param matchedProperties query properties this dataset declares
 * @param matchedKeywords train keywords this station also declares
 * @param reason          why it was excluded, or how it qualified
 */
public record StationMatch(
        Station station,
        boolean relevant,
        double score,
        List<String> matchedClasses,
        List<String> matchedProperties,
        List<String> matchedKeywords,
        String reason
) {

    public static final String REASON_NO_SHARED_VOCABULARY =
            "dataset declares none of the classes or properties this query references";

    public static final String REASON_ONLY_GENERIC_VOCABULARY =
            "the only shared terms are declared by every station, so they say nothing "
                    + "about where this query belongs";

    public static final String REASON_NO_DECLARED_VOCABULARY =
            "station publishes no VoID dataset description, so its content is unknown";

    public static final String REASON_WRONG_TRAIN_TYPE =
            "station does not implement the interaction mechanism this train needs";

    public int matchedTermCount() {
        return matchedClasses.size() + matchedProperties.size();
    }

    /** Classes and properties together, in a stable order, deduplicated. */
    public List<String> matchedTerms() {
        final Set<String> merged = new LinkedHashSet<>(matchedClasses);
        merged.addAll(matchedProperties);
        return List.copyOf(merged);
    }
}
