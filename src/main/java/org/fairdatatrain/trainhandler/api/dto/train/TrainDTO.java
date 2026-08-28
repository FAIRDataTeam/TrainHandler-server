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
package org.fairdatatrain.trainhandler.api.dto.train;

import lombok.*;
import org.fairdatatrain.trainhandler.api.dto.traingarage.TrainGarageSimpleDTO;
import org.fairdatatrain.trainhandler.api.dto.traintype.TrainTypeSimpleDTO;
import org.fairdatatrain.trainhandler.data.model.enums.SyncItemStatus;

import java.util.List;
import java.util.UUID;

@AllArgsConstructor
@NoArgsConstructor
@Getter
@Setter
@Builder(toBuilder = true)
public class TrainDTO {

    private UUID uuid;

    private String uri;

    private String title;

    private String description;

    private List<String> keywords;

    private SyncItemStatus status;

    private String metadata;

    /** The resolved payload -- for a SPARQL train, the query itself. */
    private String queryText;

    /** Classes the payload references, used to route it to stations. */
    private List<String> queryClasses;

    /** Properties the payload references, used to route it to stations. */
    private List<String> queryProperties;

    private Boolean softDeleted;

    private TrainGarageSimpleDTO garage;

    private List<TrainTypeSimpleDTO> types;

    private String lastContactAt;

    private String createdAt;

    private String updatedAt;
}
