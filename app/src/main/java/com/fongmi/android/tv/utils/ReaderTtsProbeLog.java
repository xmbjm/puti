package com.fongmi.android.tv.utils;

import android.app.Application;
import android.content.Context;
import android.os.Build;
import android.os.Process;
import android.os.SystemClock;

import com.fongmi.android.tv.BuildConfig;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Small, durable probe trace for the merged reader and read-aloud startup.
 *
 * <p>Events are synchronously appended and fd-synced in no-backup app storage. Two bounded
 * segments are retained; a session identifier is random per reader Activity and is not a device
 * identifier. The trace deliberately accepts only bounded, one-line details and callers must not
 * pass book text, titles, voice names, URLs, accounts, or tokens.
 */
public final class ReaderTtsProbeLog {

    private static final String DIRECTORY = "crash";
    private static final String FILE_NAME = "reader-tts-probe-v3.log";
    private static final String HEADER = "# reader-tts-probe v3";
    private static final String LEGACY_FILE_NAME = "reader-tts-probe.txt";
    private static final int MAX_SEGMENT_BYTES = 128 << 10;
    private static final int MAX_HEALTH_BYTES = 8 << 10;
    private static final int MAX_DETAIL_CHARS = 1200;
    private static final int MAX_OUTPUT_CHARS = 48 << 10;
    private static final int MAX_OUTPUT_LINES = 384;
    private static final long RECENT_WINDOW_MS = 24 * 60 * 60_000L;

    private static final Map<String, Long> NEXT_SEQUENCE = new HashMap<>();
    private static volatile String activeSessionId;

    private ReaderTtsProbeLog() {
    }

    /** Start a fresh reader-module session and persist its first event before the page is loaded. */
    public static synchronized String beginSession(Context context, String detail) {
        String sessionId = UUID.randomUUID().toString().replace("-", "");
        activeSessionId = sessionId;
        NEXT_SEQUENCE.put(sessionId, 0L);
        record(context, sessionId, "reader.session.begin", detail);
        return sessionId;
    }

    /** Used by the same-process foreground service before it receives its first start command. */
    public static String activeSessionId() {
        return activeSessionId;
    }

    /** Bind subsequent same-process service events to the reader request that launched the service. */
    public static void activateSession(String sessionId) {
        if (sessionId != null && !sessionId.isEmpty()) activeSessionId = safeSession(sessionId);
    }

    /** Record against the active reader session. Non-reader service events remain explicitly orphaned. */
    public static boolean record(Context context, String event, String detail) {
        return record(context, activeSessionId, event, detail);
    }

    /** Record one event with an explicit session so a service start remains tied to its reader. */
    public static synchronized boolean record(Context context, String sessionId, String event, String detail) {
        EvidenceFiles files = files(context);
        String safeSession = safeSession(sessionId);
        long sequence = nextSequence(safeSession);
        if (files == null) return false;
        return append(files.current, files.previous, files.health, SystemClock.elapsedRealtime(),
                System.currentTimeMillis(), Process.myPid(), currentProcessName(), safeSession,
                sequence, event, detail);
    }

    /** Recent reader sessions and explicit storage/coverage status for a crash-session export. */
    public static String recentCrashContext(Context context) {
        Context app = context;
        try {
            if (context != null && context.getApplicationContext() != null) app = context.getApplicationContext();
        } catch (RuntimeException ignored) {
            // The export still reports unavailable storage rather than hiding the probe section.
        }
        String metadata = metadata();
        EvidenceFiles files = files(app);
        return recentCrashContext(files, SystemClock.elapsedRealtime(), System.currentTimeMillis(),
                RECENT_WINDOW_MS, metadata);
    }

    static synchronized boolean append(File file, long elapsedMs, long wallMs, int pid,
                                       String event, String detail) {
        return append(file, elapsedMs, wallMs, pid, "unknown", event, detail);
    }

    static synchronized boolean append(File file, long elapsedMs, long wallMs, int pid,
                                       String processName, String event, String detail) {
        String session = "test-session";
        long sequence = nextSequence(file == null ? session : file.getAbsolutePath() + "|" + session);
        return append(file, sibling(file, ".previous"), sibling(file, ".health"), elapsedMs, wallMs,
                pid, processName, session, sequence, event, detail);
    }

    static synchronized boolean append(File file, File previous, File health, long elapsedMs, long wallMs,
                                       int pid, String processName, String sessionId, long sequence,
                                       String event, String detail) {
        if (file == null || elapsedMs < 0 || pid <= 0 || sequence <= 0) return false;
        String safeProcess = safeToken(processName, 128);
        String safeEvent = safeEvent(event);
        String safeSession = safeSession(sessionId);
        String safeDetail = CrashLogText.oneLine(detail);
        if (safeDetail.length() > MAX_DETAIL_CHARS) safeDetail = safeDetail.substring(0, MAX_DETAIL_CHARS) + " [truncated]";
        String line = "elapsedMs=" + elapsedMs + " wallMs=" + Math.max(0L, wallMs)
                + " session=" + safeSession + " seq=" + sequence + " pid=" + pid
                + " process=" + safeProcess + " event=" + safeEvent
                + (safeDetail.isEmpty() ? "" : " detail=" + safeDetail) + "\n";
        byte[] bytes = line.getBytes(StandardCharsets.UTF_8);
        byte[] header = (HEADER + "\n").getBytes(StandardCharsets.UTF_8);
        if (bytes.length + header.length > MAX_SEGMENT_BYTES) {
            noteWriteFailure(health, wallMs, safeSession, sequence, safeEvent, "event-too-large");
            return false;
        }

        String stage = "directory";
        try {
            File parent = file.getParentFile();
            if (parent != null && !parent.isDirectory() && !parent.mkdirs() && !parent.isDirectory()) {
                noteWriteFailure(health, wallMs, safeSession, sequence, safeEvent, stage);
                return false;
            }
            long currentLength = file.isFile() ? file.length() : 0L;
            long newBytes = currentLength == 0 ? header.length + bytes.length : bytes.length;
            if (currentLength > 0 && currentLength + newBytes > MAX_SEGMENT_BYTES) {
                stage = "rotate";
                if (previous != null && previous.exists()) {
                    noteHistoryRollover(health, wallMs, safeSession);
                    if (!previous.delete()) {
                        noteWriteFailure(health, wallMs, safeSession, sequence, safeEvent, stage);
                        return false;
                    }
                }
                if (!file.renameTo(previous)) {
                    noteWriteFailure(health, wallMs, safeSession, sequence, safeEvent, stage);
                    return false;
                }
            }
            stage = "append-or-sync";
            try (FileOutputStream output = new FileOutputStream(file, true)) {
                if (file.length() == 0) output.write(header);
                output.write(bytes);
                output.flush();
                output.getFD().sync();
            }
            return true;
        } catch (IOException | RuntimeException ignored) {
            noteWriteFailure(health, wallMs, safeSession, sequence, safeEvent, stage);
            return false;
        }
    }

    static String recentCrashContext(File file, long nowElapsedMs, long lookbackMs) {
        return recentCrashContext(file, nowElapsedMs, System.currentTimeMillis(), lookbackMs,
                "version=unknown versionCode=unknown buildTime=unknown buildTag=unknown"
                        + " gitRevision=unknown gitState=unknown collectorProcess=unknown collectorPid=unknown");
    }

    static String recentCrashContext(File file, long nowElapsedMs, long lookbackMs, String metadata) {
        EvidenceFiles files = file == null ? null : new EvidenceFiles(file, sibling(file, ".previous"),
                sibling(file, ".health"), sibling(file, ".health.previous"), sibling(file, ".legacy"));
        return recentCrashContext(files, nowElapsedMs, System.currentTimeMillis(), lookbackMs, metadata);
    }

    static String recentCrashContext(File file, long nowElapsedMs, long nowWallMs, long lookbackMs, String metadata) {
        EvidenceFiles files = file == null ? null : new EvidenceFiles(file, sibling(file, ".previous"),
                sibling(file, ".health"), sibling(file, ".health.previous"), sibling(file, ".legacy"));
        return recentCrashContext(files, nowElapsedMs, nowWallMs, lookbackMs, metadata);
    }

    private static String recentCrashContext(EvidenceFiles files, long nowElapsedMs, long nowWallMs,
                                             long lookbackMs, String metadata) {
        String readStatus = files == null ? "unavailable" : "missing";
        List<ProbeEvent> events = new ArrayList<>();
        int readFailures = 0;
        int incompleteLines = 0;
        int healthFailures = 0;
        int healthReadFailures = 0;
        boolean healthJournalPresent = false;
        int historyRollovers = 0;
        int corruptLines = 0;
        boolean anyProbeFile = false;
        if (files != null) {
            File[] segments = new File[]{files.previous, files.current};
            for (File segment : segments) {
                if (segment == null || !segment.exists()) continue;
                anyProbeFile = true;
                SegmentResult result = readSegment(segment);
                readFailures += result.readFailures;
                incompleteLines += result.incompleteLines;
                corruptLines += result.corruptLines;
                events.addAll(result.events);
            }
            File legacy = files.legacy;
            if (legacy != null && legacy.isFile()) {
                SegmentResult result = readLegacyV2(legacy);
                readFailures += result.readFailures;
                incompleteLines += result.incompleteLines;
                corruptLines += result.corruptLines;
                events.addAll(result.events);
                anyProbeFile = true;
            }
            HealthResult previousHealth = readHealth(files.healthPrevious);
            HealthResult currentHealth = readHealth(files.health);
            healthFailures += previousHealth.writeFailures + currentHealth.writeFailures;
            healthReadFailures += previousHealth.readFailures + currentHealth.readFailures;
            healthJournalPresent = previousHealth.present || currentHealth.present;
            readFailures += healthReadFailures;
            historyRollovers += readHistoryRollovers(files.healthPrevious);
            historyRollovers += readHistoryRollovers(files.health);
        }
        if (!anyProbeFile && healthFailures == 0) {
            readStatus = files == null ? "unavailable" : "missing";
        } else if (events.isEmpty() && readFailures > 0) {
            readStatus = "unreadable";
        } else if (events.isEmpty()) {
            readStatus = "missing";
        } else {
            readStatus = "ok";
        }

        String latestSession = "none";
        for (int i = events.size() - 1; i >= 0; i--) {
            if (!"legacy-v2".equals(events.get(i).sessionId)) {
                latestSession = events.get(i).sessionId;
                break;
            }
        }
        Set<String> selectedSessions = new LinkedHashSet<>();
        int omittedSessions = 0;
        Set<String> allRecentSessions = new HashSet<>();
        for (int i = events.size() - 1; i >= 0; i--) {
            ProbeEvent event = events.get(i);
            if ("legacy-v2".equals(event.sessionId) || isRecent(event, nowElapsedMs, nowWallMs, lookbackMs)
                    || event.sessionId.equals(latestSession)) allRecentSessions.add(event.sessionId);
        }
        selectedSessions.add(latestSession);
        for (int i = events.size() - 1; i >= 0; i--) {
            ProbeEvent event = events.get(i);
            if (!allRecentSessions.contains(event.sessionId) || selectedSessions.contains(event.sessionId)) continue;
            if (selectedSessions.size() < 4) selectedSessions.add(event.sessionId);
            else omittedSessions++;
        }
        if (selectedSessions.contains("none")) selectedSessions.remove("none");

        List<ProbeEvent> selected = new ArrayList<>();
        for (ProbeEvent event : events) if (selectedSessions.contains(event.sessionId)) selected.add(event);
        Map<String, Long> lastSequence = new HashMap<>();
        Map<String, Boolean> hasBegin = new HashMap<>();
        for (ProbeEvent event : events) {
            if ("legacy-v2".equals(event.sessionId)) continue;
            Long previous = lastSequence.put(event.sessionId, event.sequence);
            if (previous != null && event.sequence != previous + 1) corruptLines++;
            if ("reader.session.begin".equals(event.event)) hasBegin.put(event.sessionId, true);
        }
        int missingStarts = 0;
        for (String session : allRecentSessions) {
            if (!"legacy-v2".equals(session) && !Boolean.TRUE.equals(hasBegin.get(session))) missingStarts++;
        }

        boolean truncated = omittedSessions > 0;
        int omittedEvents = 0;
        List<String> outputLines = new ArrayList<>();
        int latestBeginIndex = -1;
        for (int i = 0; i < selected.size(); i++) {
            ProbeEvent event = selected.get(i);
            if (latestSession.equals(event.sessionId) && "reader.session.begin".equals(event.event)) {
                latestBeginIndex = i;
                break;
            }
        }
        int start = Math.max(0, selected.size() - MAX_OUTPUT_LINES);
        if (start > 0) {
            truncated = true;
            omittedEvents += start;
            if (latestBeginIndex >= 0 && latestBeginIndex < start) start++;
        }
        if (start > selected.size()) start = selected.size();
        for (int i = start; i < selected.size(); i++) outputLines.add(selected.get(i).line);
        if (start > 0 && latestBeginIndex >= 0 && latestBeginIndex < start && outputLines.size() < MAX_OUTPUT_LINES) {
            outputLines.add(0, selected.get(latestBeginIndex).line);
        }
        int chars = 0;
        for (String line : outputLines) chars += line.length() + 1;
        while (!outputLines.isEmpty() && chars > MAX_OUTPUT_CHARS) {
            int removeIndex = outputLines.size() > 1 && latestBeginIndex >= 0
                    && outputLines.get(0).contains("event=reader.session.begin") ? 1 : 0;
            chars -= outputLines.remove(removeIndex).length() + 1;
            omittedEvents++;
            truncated = true;
        }

        boolean partial = readFailures > 0 || incompleteLines > 0 || corruptLines > 0 || healthFailures > 0
                || historyRollovers > 0
                || missingStarts > 0 || omittedSessions > 0 || truncated;
        if (events.isEmpty() && (readFailures > 0 || healthFailures > 0)) partial = true;
        if (partial && !"unavailable".equals(readStatus) && !"unreadable".equals(readStatus)) readStatus = "partial";
        String writeFailureCount = healthJournalPresent && healthReadFailures == 0
                ? Integer.toString(healthFailures) : "unknown";
        String healthEvidence = healthReadFailures > 0 ? "unreadable"
                : healthJournalPresent ? "readable" : files == null ? "unavailable" : "absent";
        StringBuilder out = new StringBuilder(Math.min(MAX_OUTPUT_CHARS + 2048, chars + 1600));
        out.append(HEADER).append(" status=").append(readStatus)
                .append(" events=").append(outputLines.size())
                .append(" sessions=").append(selectedSessions.size())
                .append(" latestSession=").append(safeSession(latestSession))
                .append(" writeFailures=").append(writeFailureCount)
                .append(" healthEvidence=").append(healthEvidence)
                .append(" healthReadFailures=").append(healthReadFailures)
                .append(" historyRollovers=").append(historyRollovers)
                .append(" readFailures=").append(readFailures)
                .append(" incompleteLines=").append(incompleteLines)
                .append(" sequenceGapsOrCorruptLines=").append(corruptLines)
                .append(" missingSessionStarts=").append(missingStarts)
                .append(" omittedEvents=").append(omittedEvents)
                .append(" omittedSessions=").append(omittedSessions).append('\n');
        out.append("# app ").append(CrashLogText.oneLine(metadata)).append('\n');
        out.append("# retention=two-segment rolling journal; current reader session is not limited to 10 minutes.\n");
        out.append("# privacy=book title/text, voice names, URLs, accounts, tokens and device identifiers are not recorded.\n");
        out.append("# limitation=if both event and health writes fail, the missing event cannot be reconstructed; status is best-effort.\n");
        if ("absent".equals(healthEvidence)) out.append("# writeFailures=unknown: no durable health journal exists; this is not evidence of zero failed writes.\n");
        if ("unreadable".equals(healthEvidence)) out.append("# writeFailures=unknown: one or more health journals could not be read.\n");
        if (files == null) out.append("# Probe storage path could not be resolved.\n");
        if (events.isEmpty()) out.append("# No valid recent reader probe events are available; see status and failure counters above.\n");
        if (incompleteLines > 0) out.append("# Unterminated final lines were discarded; the segment ended during an incomplete write.\n");
        if (healthFailures > 0) out.append("# A separate health journal contains one or more failed probe writes; event details are not copied into it.\n");
        if (historyRollovers > 0) out.append("# Older probe history was rolled out of the two-segment retention window; historyRollovers counts recorded boundaries.\n");
        if (missingStarts > 0) out.append("# Some retained session events have no retained session-begin marker; earlier history may have rolled off.\n");
        if (truncated) out.append("# Export was bounded; omittedEvents/omittedSessions state the count excluded from this section.\n");
        for (String line : outputLines) out.append(line).append('\n');
        return out.toString();
    }

    static String formatMetadata(String version, long versionCode, String buildTime, String buildTag,
                                 String gitRevision, String gitState, String processName, int pid) {
        return "version=" + safeToken(version, 64)
                + " versionCode=" + (versionCode >= 0 ? versionCode : 0)
                + " buildTime=" + safeToken(buildTime, 32)
                + " buildTag=" + safeToken(buildTag, 96)
                + " gitRevision=" + safeToken(gitRevision, 48)
                + " gitState=" + safeToken(gitState, 24)
                + " collectorProcess=" + safeToken(processName, 128)
                + " collectorPid=" + (pid > 0 ? pid : 0);
    }

    private static String metadata() {
        return formatMetadata(BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE, BuildConfig.BUILD_TIME,
                BuildConfig.BUILD_TAG, BuildConfig.GIT_REVISION, BuildConfig.GIT_STATE,
                currentProcessName(), Process.myPid());
    }

    private static boolean isRecent(ProbeEvent event, long nowElapsedMs, long nowWallMs, long lookbackMs) {
        if (lookbackMs <= 0) return false;
        boolean elapsedRecent = event.elapsedMs > 0 && event.elapsedMs <= nowElapsedMs
                && nowElapsedMs - event.elapsedMs <= lookbackMs;
        boolean wallRecent = event.wallMs > 0 && event.wallMs <= nowWallMs
                && nowWallMs - event.wallMs <= lookbackMs;
        return elapsedRecent || wallRecent;
    }

    private static SegmentResult readSegment(File file) {
        SegmentResult result = new SegmentResult();
        byte[] bytes = readBytes(file, MAX_SEGMENT_BYTES + 1);
        if (bytes == null) {
            result.readFailures++;
            return result;
        }
        if (bytes.length > MAX_SEGMENT_BYTES) result.corruptLines++;
        String raw = new String(bytes, StandardCharsets.UTF_8);
        if (!raw.endsWith("\n")) result.incompleteLines++;
        String[] lines = raw.split("\n", -1);
        if (lines.length == 0 || !HEADER.equals(lines[0].replace("\r", ""))) {
            result.corruptLines++;
            return result;
        }
        // Always exclude the trailing split item: it is empty after a complete newline, or the
        // incomplete final record when a process died during append. Count that case once above.
        int end = Math.max(1, lines.length - 1);
        for (int i = 1; i < end; i++) {
            String line = lines[i].replace("\r", "");
            ProbeEvent event = parseLine(line, true);
            if (event == null) result.corruptLines++;
            else result.events.add(event);
        }
        return result;
    }

    private static SegmentResult readLegacyV2(File file) {
        SegmentResult result = new SegmentResult();
        byte[] bytes = readBytes(file, MAX_SEGMENT_BYTES + 1);
        if (bytes == null) {
            result.readFailures++;
            return result;
        }
        String raw = new String(bytes, StandardCharsets.UTF_8);
        if (!raw.endsWith("\n")) result.incompleteLines++;
        String[] lines = raw.split("\n", -1);
        int end = lines.length - (raw.endsWith("\n") ? 1 : 0);
        for (int i = 1; i < end; i++) {
            ProbeEvent event = parseLine(lines[i].replace("\r", ""), false);
            if (event != null) result.events.add(event);
        }
        return result;
    }

    private static ProbeEvent parseLine(String line, boolean hasSession) {
        if (line == null || line.length() > MAX_DETAIL_CHARS + 512) return null;
        String[] fields = line.split(" ", 8);
        try {
            int eventField = hasSession ? 6 : 4;
            if (fields.length <= eventField) return null;
            long elapsed = value(fields[0], "elapsedMs=");
            long wall = value(fields[1], "wallMs=");
            String session = hasSession ? safeSession(valueString(fields[2], "session=")) : "legacy-v2";
            long sequence = hasSession ? value(fields[3], "seq=") : 0;
            int pid = (int) value(fields[hasSession ? 4 : 2], "pid=");
            String process = safeToken(valueString(fields[hasSession ? 5 : 3], "process="), 128);
            String event = safeEvent(valueString(fields[eventField], "event="));
            String detail = fields.length > eventField + 1 ? CrashLogText.oneLine(fields[eventField + 1].replaceFirst("^detail=", "")) : "";
            if (elapsed < 0 || wall < 0 || pid <= 0 || (hasSession && sequence <= 0)) return null;
            String normalized = "elapsedMs=" + elapsed + " wallMs=" + wall + " session=" + session
                    + " seq=" + sequence + " pid=" + pid + " process=" + process + " event=" + event
                    + (detail.isEmpty() ? "" : " detail=" + detail);
            return new ProbeEvent(elapsed, wall, session, sequence, event, normalized);
        } catch (RuntimeException ignored) {
            return null;
        }
    }

    private static long value(String field, String prefix) {
        return Long.parseLong(valueString(field, prefix));
    }

    private static String valueString(String field, String prefix) {
        if (field == null || !field.startsWith(prefix)) throw new IllegalArgumentException("field");
        return field.substring(prefix.length());
    }

    private static byte[] readBytes(File file, int maxBytes) {
        if (file == null || !file.isFile() || !file.canRead()) return null;
        try (FileInputStream input = new FileInputStream(file);
             ByteArrayOutputStream output = new ByteArrayOutputStream((int) Math.min(file.length(), maxBytes))) {
            byte[] buffer = new byte[4096];
            int count;
            while ((count = input.read(buffer)) > 0 && output.size() < maxBytes) {
                int accepted = Math.min(count, maxBytes - output.size());
                output.write(buffer, 0, accepted);
            }
            return output.toByteArray();
        } catch (IOException | RuntimeException ignored) {
            return null;
        }
    }

    private static HealthResult readHealth(File file) {
        if (file == null || !file.exists()) return new HealthResult(false, 0, 0);
        byte[] bytes = readBytes(file, MAX_HEALTH_BYTES + 1);
        if (bytes == null) return new HealthResult(true, 0, 1);
        int count = 0;
        String raw = new String(bytes, StandardCharsets.UTF_8);
        for (String line : raw.split("\\r\\n|\\r|\\n")) if (line.startsWith("write-failure ")) count++;
        return new HealthResult(true, count, 0);
    }

    private static int readHistoryRollovers(File file) {
        if (file == null || !file.isFile()) return 0;
        byte[] bytes = readBytes(file, MAX_HEALTH_BYTES + 1);
        if (bytes == null) return 0;
        int count = 0;
        String raw = new String(bytes, StandardCharsets.UTF_8);
        for (String line : raw.split("\\r\\n|\\r|\\n")) if (line.startsWith("history-rollover ")) count++;
        return count;
    }

    private static void noteHistoryRollover(File health, long wallMs, String session) {
        if (health == null) return;
        byte[] bytes = ("history-rollover wallMs=" + Math.max(0L, wallMs) + " session=" + safeSession(session)
                + " reason=older-segment-replaced\n").getBytes(StandardCharsets.UTF_8);
        try {
            File parent = health.getParentFile();
            if (parent != null && !parent.isDirectory() && !parent.mkdirs() && !parent.isDirectory()) return;
            if (health.isFile() && health.length() + bytes.length > MAX_HEALTH_BYTES) {
                File older = sibling(health, ".previous");
                if (older.exists() && !older.delete()) return;
                if (!health.renameTo(older)) return;
            }
            try (FileOutputStream output = new FileOutputStream(health, true)) {
                output.write(bytes);
                output.flush();
                output.getFD().sync();
            }
        } catch (IOException | RuntimeException ignored) {
            // The fixed two-segment retention bound is still stated in every export.
        }
    }

    private static void noteWriteFailure(File health, long wallMs, String session, long sequence,
                                         String event, String stage) {
        if (health == null) return;
        String line = "write-failure wallMs=" + Math.max(0L, wallMs) + " session=" + safeSession(session)
                + " seq=" + Math.max(0L, sequence) + " event=" + safeEvent(event)
                + " stage=" + safeToken(stage, 32) + "\n";
        byte[] bytes = line.getBytes(StandardCharsets.UTF_8);
        try {
            File parent = health.getParentFile();
            if (parent != null && !parent.isDirectory() && !parent.mkdirs() && !parent.isDirectory()) return;
            if (health.isFile() && health.length() + bytes.length > MAX_HEALTH_BYTES) {
                File older = sibling(health, ".previous");
                if (older.exists() && !older.delete()) return;
                if (!health.renameTo(older)) return;
            }
            try (FileOutputStream output = new FileOutputStream(health, true)) {
                output.write(bytes);
                output.flush();
                output.getFD().sync();
            }
        } catch (IOException | RuntimeException ignored) {
            // If event and health storage both fail, the export can only report missing/partial evidence.
        }
    }

    private static EvidenceFiles files(Context context) {
        if (context == null) return null;
        try {
            Context app = context.getApplicationContext();
            if (app != null) context = app;
            File base = context.getNoBackupFilesDir();
            if (base == null) return null;
            File directory = new File(base, DIRECTORY);
            File current = new File(directory, FILE_NAME);
            return new EvidenceFiles(current, sibling(current, ".previous"), sibling(current, ".health"),
                    sibling(sibling(current, ".health"), ".previous"), new File(directory, LEGACY_FILE_NAME));
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static File sibling(File file, String suffix) {
        return file == null ? null : new File(file.getPath() + suffix);
    }

    private static synchronized long nextSequence(String key) {
        long next = NEXT_SEQUENCE.getOrDefault(key, 0L) + 1;
        NEXT_SEQUENCE.put(key, next);
        return next;
    }

    private static String currentProcessName() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            try {
                String name = Application.getProcessName();
                if (name != null && !name.isEmpty()) return name;
            } catch (RuntimeException ignored) {
                // Fall back to the process command line on older or restricted runtimes.
            }
        }
        try (FileInputStream input = new FileInputStream("/proc/self/cmdline")) {
            byte[] bytes = new byte[256];
            int count = input.read(bytes);
            int length = 0;
            while (length < count && bytes[length] != 0) length++;
            if (length > 0) return new String(bytes, 0, length, StandardCharsets.UTF_8);
        } catch (IOException | RuntimeException ignored) {
            // Do not expose raw system errors in a crash export.
        }
        return "unknown";
    }

    private static String safeEvent(String event) {
        if (event == null || event.isEmpty()) return "event";
        StringBuilder out = new StringBuilder(Math.min(event.length(), 64));
        for (int i = 0; i < event.length() && out.length() < 64; i++) {
            char c = event.charAt(i);
            if ((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z')
                    || (c >= '0' && c <= '9') || c == '.' || c == '_' || c == '-') out.append(c);
            else out.append('_');
        }
        return out.length() == 0 ? "event" : out.toString();
    }

    private static String safeSession(String session) {
        if (session == null || session.isEmpty()) return "orphan";
        StringBuilder out = new StringBuilder(Math.min(session.length(), 48));
        for (int i = 0; i < session.length() && out.length() < 48; i++) {
            char c = session.charAt(i);
            if ((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9') || c == '-' || c == '_') out.append(c);
            else out.append('_');
        }
        return out.length() == 0 ? "orphan" : out.toString();
    }

    private static String safeToken(String value, int maxChars) {
        String clean = CrashLogText.oneLine(value).trim();
        StringBuilder out = new StringBuilder(Math.min(clean.length(), maxChars));
        for (int i = 0; i < clean.length() && out.length() < maxChars; i++) {
            char c = clean.charAt(i);
            if ((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9')
                    || c == '.' || c == '_' || c == '-' || c == ':' || c == '+') out.append(c);
            else out.append('_');
        }
        return out.length() == 0 ? "unknown" : out.toString();
    }

    private static final class EvidenceFiles {
        final File current;
        final File previous;
        final File health;
        final File healthPrevious;
        final File legacy;
        EvidenceFiles(File current, File previous, File health, File healthPrevious, File legacy) {
            this.current = current;
            this.previous = previous;
            this.health = health;
            this.healthPrevious = healthPrevious;
            this.legacy = legacy;
        }
    }

    private static final class SegmentResult {
        final List<ProbeEvent> events = new ArrayList<>();
        int readFailures;
        int incompleteLines;
        int corruptLines;
    }

    private static final class HealthResult {
        final boolean present;
        final int writeFailures;
        final int readFailures;
        HealthResult(boolean present, int writeFailures, int readFailures) {
            this.present = present;
            this.writeFailures = writeFailures;
            this.readFailures = readFailures;
        }
    }

    private static final class ProbeEvent {
        final long elapsedMs;
        final long wallMs;
        final String sessionId;
        final long sequence;
        final String event;
        final String line;
        ProbeEvent(long elapsedMs, long wallMs, String sessionId, long sequence, String event, String line) {
            this.elapsedMs = elapsedMs;
            this.wallMs = wallMs;
            this.sessionId = sessionId;
            this.sequence = sequence;
            this.event = event;
            this.line = line;
        }
    }
}
