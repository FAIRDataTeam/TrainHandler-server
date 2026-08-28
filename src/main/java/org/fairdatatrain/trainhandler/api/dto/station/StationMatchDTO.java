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
package org.fairdatatrain.trainhandler.api.dto.station;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.List;
import java.util.UUID;

/**
 * One station's standing with respect to a train, with the evidence.
 *
 * <p>The excluded stations are returned too, each with its reason. A caller that
 * cannot see why a station was skipped has no way to tell a correct routing
 * decision from a metadata mistake, and "the query went somewhere I did not
 * expect" is the first question anyone asks of a system like this.
 */
@NoArgsConstructor
@AllArgsConstructor
@Getter
@Setter
@Builder(toBuilder = true)
public class StationMatchDTO {

    private UUID stationUuid;

    private String title;

    private String uri;

    /** Whether the train should be dispatched here. */
    private Boolean relevant;

    /** Weighted total; comparable only against other results of the same call. */
    private Double score;

    /** Query classes this station's dataset declares. */
    private List<String> matchedClasses;

    /** Query properties this station's dataset declares. */
    private List<String> matchedProperties;

    /** Train keywords this station also declares. */
    private List<String> matchedKeywords;

    /** How it qualified, or why it did not. */
    private String reason;
}
