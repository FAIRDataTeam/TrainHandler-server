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
package org.fairdatatrain.trainhandler.service.dispatch;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.fairdatatrain.trainhandler.config.DispatcherConfig;
import org.fairdatatrain.trainhandler.config.properties.SigningProperties;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.PrivateKey;
import java.security.Signature;
import java.security.spec.PKCS8EncodedKeySpec;
import java.util.Base64;

/**
 * Signs an outgoing train dispatch with the handler's Ed25519 private key so a
 * station can authenticate the caller. The signature covers a canonical string
 * built from the identity, a timestamp, and every dispatch-payload field, which
 * binds the request to this handler, the specific job/train, and the callback
 * URLs (preventing tampering) while a fresh timestamp limits replay.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class DispatchSigner {

    public static final String HEADER_ID = "X-FDT-Handler-Id";

    public static final String HEADER_TIMESTAMP = "X-FDT-Timestamp";

    public static final String HEADER_SIGNATURE = "X-FDT-Signature";

    private static final String ALGORITHM = "Ed25519";

    private final DispatcherConfig dispatcherConfig;

    public boolean isEnabled() {
        final SigningProperties signing = dispatcherConfig.getSigning();
        return signing != null && signing.isEnabled();
    }

    /**
     * Builds the exact string that both the handler and the station sign/verify.
     * The station reconstructs this from the received DTO and headers, so the
     * field order and separator MUST stay identical on both sides.
     */
    public static String canonicalString(
            String handlerId, long timestamp, DispatchPayload payload
    ) {
        return String.join("\n",
                handlerId,
                Long.toString(timestamp),
                String.valueOf(payload.getJobUuid()),
                payload.getTrainUri(),
                payload.getCallbackEventLocation(),
                payload.getCallbackArtifactLocation(),
                payload.getSecret()
        );
    }

    public SignedHeaders sign(DispatchPayload payload) {
        final SigningProperties signing = dispatcherConfig.getSigning();
        final String identity = signing.getIdentity();
        final long timestamp = System.currentTimeMillis();
        final String canonical = canonicalString(identity, timestamp, payload);
        try {
            final Signature signature = Signature.getInstance(ALGORITHM);
            signature.initSign(loadPrivateKey(signing.getPrivateKey()));
            signature.update(canonical.getBytes(StandardCharsets.UTF_8));
            final String encoded = Base64.getEncoder().encodeToString(signature.sign());
            return new SignedHeaders(identity, timestamp, encoded);
        }
        catch (Exception exception) {
            throw new RuntimeException(
                    "Failed to sign dispatch: " + exception.getMessage(), exception
            );
        }
    }

    private PrivateKey loadPrivateKey(String base64Pkcs8) throws Exception {
        final byte[] der = Base64.getDecoder().decode(base64Pkcs8.trim());
        return KeyFactory.getInstance(ALGORITHM)
                .generatePrivate(new PKCS8EncodedKeySpec(der));
    }

    public record SignedHeaders(String identity, long timestamp, String signature) {
    }
}
