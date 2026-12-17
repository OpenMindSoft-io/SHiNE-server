package sync.model;

import java.util.List;

public record SnapshotResult(
        long snapshotSlot,
        List<ProgramAccountUpdate> accounts
) {
}
