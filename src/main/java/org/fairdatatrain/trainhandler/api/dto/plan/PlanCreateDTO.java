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
package org.fairdatatrain.trainhandler.api.dto.plan;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import javax.validation.constraints.NotBlank;
import javax.validation.constraints.NotNull;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@AllArgsConstructor
@NoArgsConstructor
@Getter
@Setter
public class PlanCreateDTO {

    @NotNull
    private UUID trainUuid;

    // Optional: empty or absent together with resolveTargets=true asks the
    // handler to work out the targets itself. PlanService rejects a request that
    // names no targets and does not ask for resolution.
    private List<PlanTargetChangeDTO> targets = new ArrayList<>();

    /**
     * Resolve the targets from published metadata instead of naming them.
     *
     * <p>When true and {@code targets} is empty, the handler matches the train's
     * payload vocabulary against what each station declares its dataset contains
     * and dispatches only to the stations that can answer. The rationale is kept
     * on each target, so a plan records why it went where it went.
     */
    private Boolean resolveTargets = false;

    @NotBlank
    private String displayName;

    @NotNull
    private String note;

    @NotNull
    private Boolean publishArtifacts = false;
}
