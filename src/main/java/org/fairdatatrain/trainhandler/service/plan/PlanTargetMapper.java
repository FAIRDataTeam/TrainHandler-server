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
import org.fairdatatrain.trainhandler.api.dto.plan.PlanTargetChangeDTO;
import org.fairdatatrain.trainhandler.data.model.Plan;
import org.fairdatatrain.trainhandler.data.model.PlanTarget;
import org.fairdatatrain.trainhandler.data.model.Station;
import org.fairdatatrain.trainhandler.service.discovery.StationMatch;
import org.springframework.stereotype.Component;

import java.util.UUID;

@Component
@RequiredArgsConstructor
public class PlanTargetMapper {

    public PlanTarget forPlan(Plan newPlan, PlanTargetChangeDTO targetDto, Station station) {
        return PlanTarget.builder()
                .uuid(UUID.randomUUID())
                .plan(newPlan)
                .station(station)
                .publishArtifacts(targetDto.getPublishArtifacts())
                .createdAt(newPlan.getCreatedAt())
                .updatedAt(newPlan.getUpdatedAt())
                .build();
    }

    /**
     * A target the handler chose rather than was given, carrying the score and
     * the terms that justified it. matchScore stays null on a caller-named
     * target, which is what distinguishes the two afterwards.
     */
    public PlanTarget forPlan(
            Plan newPlan, StationMatch match, Boolean publishArtifacts
    ) {
        return PlanTarget.builder()
                .uuid(UUID.randomUUID())
                .plan(newPlan)
                .station(match.station())
                .publishArtifacts(publishArtifacts)
                .matchScore(match.score())
                .matchedTerms(String.join("\n", match.matchedTerms()))
                .createdAt(newPlan.getCreatedAt())
                .updatedAt(newPlan.getUpdatedAt())
                .build();
    }
}
