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
package org.fairdatatrain.trainhandler.service.plan;

import lombok.RequiredArgsConstructor;
import org.fairdatatrain.trainhandler.data.model.Plan;
import org.fairdatatrain.trainhandler.data.model.PlanTarget;
import org.fairdatatrain.trainhandler.data.model.Train;
import org.fairdatatrain.trainhandler.service.discovery.StationDiscoveryService;
import org.fairdatatrain.trainhandler.service.discovery.StationMatch;
import org.springframework.stereotype.Component;

import javax.validation.ValidationException;
import java.util.List;

import static java.lang.String.format;

/**
 * Works out which stations a plan should target when the caller did not say.
 *
 * <p>Separate from {@link PlanService} so plan creation keeps one collaborator
 * for this rather than three, and so the "who decides the targets" question has
 * a single place to look.
 */
@Component
@RequiredArgsConstructor
public class PlanTargetResolver {

    private final StationDiscoveryService stationDiscoveryService;

    private final PlanTargetMapper planTargetMapper;

    /**
     * A plan has to get its targets from somewhere: either the caller names them
     * or it asks for them to be resolved.
     *
     * @throws ValidationException if it does neither
     */
    public void checkRequest(boolean hasTargets, boolean resolveRequested) {
        if (!hasTargets && !resolveRequested) {
            throw new ValidationException(
                    "A plan needs at least one target, or resolveTargets to find them.");
        }
    }

    /**
     * Targets for the stations whose published metadata says they can answer this
     * train, each carrying the score and terms that justified it.
     *
     * <p>Throws rather than returning an empty list when nothing matches. Plan
     * creation is transactional, so the half-built plan rolls back and the caller
     * gets the reason instead of a plan that would dispatch to nobody.
     *
     * @throws ValidationException if no station's metadata matches
     */
    public List<PlanTarget> resolveTargets(
            Plan plan, Train train, Boolean publishArtifacts
    ) {
        final List<StationMatch> matches = stationDiscoveryService.relevant(train);
        if (matches.isEmpty()) {
            throw new ValidationException(format(
                    "No station's published metadata matches train '%s'. Check that the "
                            + "stations declare their dataset content, or name the targets "
                            + "explicitly.",
                    train.getTitle()));
        }
        return matches
                .stream()
                .map(match -> {
                    return planTargetMapper.forPlan(plan, match, publishArtifacts);
                })
                .toList();
    }
}
