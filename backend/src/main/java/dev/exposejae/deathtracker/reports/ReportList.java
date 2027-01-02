package dev.exposejae.deathtracker.reports;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import dev.exposejae.deathtracker.wcl.WclModel;

/**
 * A prefix of a character's report list, newest first.
 *
 * @param complete true when Warcraft Logs has no more pages, i.e. this is the whole list
 */
public record ReportList(List<WclModel.ReportSummary> reports, boolean complete) {

    /** Whether this list can answer a request for {@code count} reports (or back to {@code since}). */
    public boolean covers(int count, Long since) {
        if (complete || reports.size() >= count) {
            return true;
        }
        if (since == null || reports.isEmpty()) {
            return false;
        }
        Long oldest = reports.getLast().startTime();
        return oldest != null && oldest < since;
    }

    /**
     * This (fresh) list followed by the reports of an {@code older} list that are older than all of ours.
     * New reports only ever appear at the top, so a short fresh list plus a long stored one is still a valid
     * prefix of the character's history.
     */
    public ReportList extendWith(ReportList older) {
        if (older == null || complete || reports.isEmpty()) {
            return this;
        }
        Set<String> codes = reports.stream().map(WclModel.ReportSummary::code).collect(Collectors.toSet());
        Long oldest = reports.getLast().startTime();
        List<WclModel.ReportSummary> merged = new ArrayList<>(reports);
        older.reports.stream()
                .filter(summary -> !codes.contains(summary.code()))
                .filter(summary -> oldest != null && summary.startTime() != null && summary.startTime() < oldest)
                .forEach(merged::add);
        // If the older list reached the end of the history, so does the merged one.
        return new ReportList(List.copyOf(merged), older.complete);
    }
}
