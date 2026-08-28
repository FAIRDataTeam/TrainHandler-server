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
import nl.dtls.fairdatapoint.vocabulary.FDT;
import org.eclipse.rdf4j.model.Model;
import org.eclipse.rdf4j.model.Resource;
import org.eclipse.rdf4j.model.Value;
import org.fairdatatrain.trainhandler.service.indexing.BaseIndexer;
import org.springframework.stereotype.Service;

import static java.lang.String.format;
import static org.fairdatatrain.trainhandler.utils.RdfUtils.getObjectBy;
import static org.fairdatatrain.trainhandler.utils.RdfUtils.getStringObjectBy;
import static org.fairdatatrain.trainhandler.utils.ValueFactoryUtils.i;

/**
 * Follows a train's metadata to the payload it carries.
 *
 * <p>Two hops, the same two the station makes at execution time: the train names
 * a payload descriptor through {@code fdt:hasPayload}, and the descriptor names
 * the payload itself through {@code fdt:payloadDownloadURL}. Resolving it here
 * as well is what lets the handler route a query it would otherwise never see —
 * today the handler passes a train URI along and only the station ever reads
 * what is inside.
 *
 * <p>Failure is not exceptional. A garage may be briefly unreachable or a train
 * may carry a payload this handler cannot interpret; either way the train stays
 * indexed and simply is not routable by content until the next refresh.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TrainPayloadResolver {

    private final BaseIndexer baseIndexer;

    /**
     * The payload text, or null if it cannot be resolved.
     *
     * @param trainUri  the train, used only for log messages
     * @param trainModel the train's own metadata graph, already fetched
     */
    public String resolve(String trainUri, Model trainModel) {
        try {
            final Resource trainResource = i(trainUri);
            final Value payloadRef = getObjectBy(trainModel, trainResource, FDT.HASPAYLOAD);
            if (payloadRef == null) {
                log.debug(format("Train %s declares no payload", trainUri));
                return null;
            }

            final Model payloadModel = baseIndexer.makeRequest(payloadRef.stringValue());
            final String downloadUrl = getStringObjectBy(
                    payloadModel, i(payloadRef.stringValue()), FDT.PAYLOADDOWNLOADURL);
            if (downloadUrl == null) {
                log.debug(format("Payload %s declares no download URL", payloadRef));
                return null;
            }

            final String payload = baseIndexer.makeTextRequest(downloadUrl);
            if (payload == null || payload.isBlank()) {
                log.debug(format("Payload %s is empty", downloadUrl));
                return null;
            }
            log.info(format("Resolved payload for train %s (%d characters)",
                    trainUri, payload.length()));
            return payload;
        }
        catch (Exception exception) {
            // Indexing must not fail because a payload is unreachable.
            log.warn(format("Could not resolve payload for train %s: %s",
                    trainUri, exception.getMessage()));
            return null;
        }
    }
}
