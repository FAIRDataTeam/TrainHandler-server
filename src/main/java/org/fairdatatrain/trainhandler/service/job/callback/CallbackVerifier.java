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
package org.fairdatatrain.trainhandler.service.job.callback;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.fairdatatrain.trainhandler.api.dto.job.JobArtifactCreateDTO;
import org.fairdatatrain.trainhandler.api.dto.job.JobEventCreateDTO;
import org.fairdatatrain.trainhandler.config.properties.CallbackAuthProperties;
import org.fairdatatrain.trainhandler.data.model.Job;
import org.fairdatatrain.trainhandler.data.model.PlanTarget;
import org.fairdatatrain.trainhandler.data.model.Station;
import org.fairdatatrain.trainhandler.exception.CallbackAuthException;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.PublicKey;
import java.security.Signature;
import java.security.spec.X509EncodedKeySpec;
import java.time.Instant;
import java.util.Base64;
import java.util.Objects;

import static java.lang.String.format;
import static org.fairdatatrain.trainhandler.utils.HashUtils.sha256Hex;

/**
 * Authenticates the job events and artifacts a station reports back, so a stored
 * result can be attributed to the station that produced it. Without this, the
 * per-job secret is the only check, and that secret is a bearer value visible to
 * anything on the dispatch path — possession of it does not prove authorship.
 *
 * <p>The trust anchor is the {@link Station} the job was dispatched to, reached via
 * {@link PlanTarget}, which binds a callback to that specific station rather than
 * to any station known to this handler.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CallbackVerifier {

    public static final String HEADER_ID = "X-FDS-Station-Id";

    public static final String HEADER_TIMESTAMP = "X-FDS-Timestamp";

    public static final String HEADER_SIGNATURE = "X-FDS-Signature";

    private static final String ALGORITHM = "Ed25519";

    // Domain separation: an event signature must not be replayable as an artifact.
    private static final String KIND_EVENT = "job-event";

    private static final String KIND_ARTIFACT = "job-artifact";

    private static final String ABSENT = "-";

    private static final long MILLIS_PER_SECOND = 1000L;

    private final CallbackAuthProperties properties;

    public void verifyEvent(Job job, Headers headers, JobEventCreateDTO payload)
            throws CallbackAuthException {
        if (!properties.isEnabled()) {
            return;
        }
        final long timestamp = requireFreshHeaders(headers);
        requireValidSignature(job, headers, canonicalEvent(
                headers.stationId(), timestamp, job.getUuid().toString(), payload
        ));
    }

    public void verifyArtifact(Job job, Headers headers, JobArtifactCreateDTO payload)
            throws CallbackAuthException {
        if (!properties.isEnabled()) {
            return;
        }
        final long timestamp = requireFreshHeaders(headers);
        requireValidSignature(job, headers, canonicalArtifact(
                headers.stationId(), timestamp, job.getUuid().toString(), payload
        ));
    }

    /**
     * MUST match the station's CallbackSigner.canonicalEvent exactly (kind tag,
     * field order and separator). Free-text fields are hashed so that a value
     * containing a newline cannot forge another message's canonical form.
     */
    private String canonicalEvent(
            String stationId,
            long timestamp,
            String handlerJobUuid,
            JobEventCreateDTO payload
    ) {
        return String.join("\n",
                KIND_EVENT,
                stationId,
                Long.toString(timestamp),
                orAbsent(handlerJobUuid),
                orAbsent(payload.getRemoteId()),
                payload.getResultStatus() == null
                        ? ABSENT : payload.getResultStatus().name(),
                epochMillis(payload.getOccurredAt()),
                sha256Hex(payload.getMessage())
        );
    }

    /**
     * MUST match the station's CallbackSigner.canonicalArtifact exactly. The
     * artifact bytes are covered transitively through {@code hash}, which
     * JobArtifactService re-computes from the decoded data before storing.
     */
    private String canonicalArtifact(
            String stationId,
            long timestamp,
            String handlerJobUuid,
            JobArtifactCreateDTO payload
    ) {
        return String.join("\n",
                KIND_ARTIFACT,
                stationId,
                Long.toString(timestamp),
                orAbsent(handlerJobUuid),
                orAbsent(payload.getRemoteId()),
                sha256Hex(payload.getDisplayName()),
                sha256Hex(payload.getFilename()),
                sha256Hex(payload.getContentType()),
                payload.getBytesize() == null
                        ? ABSENT : Long.toString(payload.getBytesize()),
                orAbsent(payload.getHash()),
                epochMillis(payload.getOccurredAt())
        );
    }

    private long requireFreshHeaders(Headers headers) throws CallbackAuthException {
        if (headers == null
                || isBlank(headers.stationId())
                || isBlank(headers.timestamp())
                || isBlank(headers.signature())) {
            throw new CallbackAuthException("Missing callback authentication headers");
        }
        final long timestamp;
        try {
            timestamp = Long.parseLong(headers.timestamp().trim());
        }
        catch (NumberFormatException exception) {
            throw new CallbackAuthException("Malformed callback timestamp");
        }
        final long skew = Math.abs(System.currentTimeMillis() - timestamp);
        if (skew > properties.getMaxClockSkewSeconds() * MILLIS_PER_SECOND) {
            throw new CallbackAuthException("Callback timestamp is outside the accepted window");
        }
        return timestamp;
    }

    private void requireValidSignature(Job job, Headers headers, String canonical)
            throws CallbackAuthException {
        final Station station = resolveStation(job);
        if (station == null) {
            throw new CallbackAuthException(
                    "Job has no target station to authenticate against", true);
        }
        if (isBlank(station.getPublicKey()) || isBlank(station.getSigningIdentity())) {
            log.warn(format(
                    "Rejected callback for job %s: station '%s' is not enrolled for signing",
                    job.getUuid(), station.getUuid()
            ));
            throw new CallbackAuthException(
                    "Station has no registered callback signing key", true);
        }
        if (!Objects.equals(headers.stationId(), station.getSigningIdentity())) {
            log.warn(format(
                    "Rejected callback for job %s: identity '%s' is not the dispatched station",
                    job.getUuid(), headers.stationId()
            ));
            throw new CallbackAuthException(
                    "Callback identity does not match the station this job was dispatched to",
                    true
            );
        }
        if (!verifySignature(station.getPublicKey(), canonical, headers.signature())) {
            log.warn(format(
                    "Invalid callback signature for job %s from station '%s'",
                    job.getUuid(), headers.stationId()
            ));
            throw new CallbackAuthException("Invalid callback signature");
        }
        log.info(format(
                "Accepted signed callback for job %s from station '%s'",
                job.getUuid(), headers.stationId()
        ));
    }

    private Station resolveStation(Job job) {
        final PlanTarget target = job.getTarget();
        return target == null ? null : target.getStation();
    }

    private boolean verifySignature(String base64PublicKey, String canonical, String signature) {
        try {
            final byte[] der = Base64.getDecoder().decode(base64PublicKey.trim());
            final PublicKey publicKey = KeyFactory.getInstance(ALGORITHM)
                    .generatePublic(new X509EncodedKeySpec(der));
            final Signature verifier = Signature.getInstance(ALGORITHM);
            verifier.initVerify(publicKey);
            verifier.update(canonical.getBytes(StandardCharsets.UTF_8));
            return verifier.verify(Base64.getDecoder().decode(signature.trim()));
        }
        catch (Exception exception) {
            log.warn(format("Signature verification error: %s", exception.getMessage()));
            return false;
        }
    }

    private static String epochMillis(Instant instant) {
        return instant == null ? ABSENT : Long.toString(instant.toEpochMilli());
    }

    private static String orAbsent(String value) {
        return value == null || value.isBlank() ? ABSENT : value;
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    /**
     * The authentication headers accompanying a station callback. All three are
     * optional at the transport level so that an unsigned request reaches the
     * verifier and is rejected with a clear reason rather than a framework error.
     */
    public record Headers(String stationId, String timestamp, String signature) {
    }
}
