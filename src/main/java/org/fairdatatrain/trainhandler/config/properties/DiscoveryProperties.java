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
package org.fairdatatrain.trainhandler.config.properties;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/**
 * Controls how a train is matched to the stations that can answer it.
 *
 * <p>Two signals are combined. A matched <em>term</em> — a class or property the
 * query names and the dataset declares — is evidence about content. A matched
 * <em>keyword</em> is prose written by whoever published the metadata. They are
 * weighted accordingly, and by default a keyword cannot select a station on its
 * own.
 */
@NoArgsConstructor
@AllArgsConstructor
@Getter
@Setter
@Configuration
@ConfigurationProperties(prefix = "discovery")
public class DiscoveryProperties {

    private static final double DEFAULT_TERM_WEIGHT = 10.0;

    // Resolve plan targets from published metadata when the caller omits them.
    // Off leaves the previous behaviour, where targets are always caller-supplied.
    private boolean enabled = true;

    // Require at least one discriminating vocabulary match. With this off, a
    // shared keyword alone can select a station whose dataset does not contain
    // the terms the query asks about -- which is how a "relevant" station comes
    // to return zero rows.
    private boolean requireTermMatch = true;

    // A matched class or property is worth this much, scaled by how few stations
    // declare it (see StationDiscoveryService).
    private double termWeight = DEFAULT_TERM_WEIGHT;

    // A matched keyword is worth this much. Deliberately far below termWeight:
    // it ranks among qualified stations rather than qualifying one.
    private double keywordWeight = 1.0;

    // Minimum shared keywords for the keyword signal to qualify a station at
    // all, and only when requireTermMatch is false.
    private int keywordThreshold = 1;

    // Ignore a shared term that this fraction of stations (or more) declare.
    // 1.0 drops only terms that literally every station has; lower values are
    // stricter. rdfs:label and "has value" are the terms this exists for.
    private double genericTermRatio = 1.0;
}
