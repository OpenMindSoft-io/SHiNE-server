package sync.model;

public record ProgramAccountUpdate(
        String address,
        String owner,
        long lamports,
        long slot,
        String dataBase64,
        boolean executable,
        Long rentEpoch
) {
}
