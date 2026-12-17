package shine.db.entities;

import java.util.Base64;
import java.util.Locale;

/**
 * Агрегатная сущность текущего состояния блокчейна.
 *
 * ВАЖНО:
 * - Убраны все поля линий line0..7 (они больше не нужны).
 * - Оставляем:
 *    last_block_number
 *    last_block_hash
 *
 * Остальные поля (login, blockchain_key, лимиты) оставлены как в проекте,
 * потому что серверу они реально нужны (ключ подписи/лимит файла).
 */
public final class BlockchainStateEntry {

    private String login;
    private int forkNumber;

    private String blockchainKey; // Base64(32)

    private long sizeLimit;
    private long fileSizeBytes;

    private int lastBlockNumber;     // было last_global_number
    private byte[] lastBlockHash;    // было last_global_hash (nullable)

    private long updatedAtMs;

    public BlockchainStateEntry() {}

    public String getBlockchainName() {
        if (login == null || login.isBlank() || forkNumber < 1 || forkNumber > 999) return null;
        return login + "-" + String.format("%03d", forkNumber);
    }
    /** Compatibility setter for API/import code; DB stores login + forkNumber. */
    public void setBlockchainName(String blockchainName) {
        if (blockchainName == null) return;
        int dash=blockchainName.lastIndexOf('-');
        if (dash <= 0 || blockchainName.length()-dash-1 != 3) throw new IllegalArgumentException("Bad blockchainName: "+blockchainName);
        int parsedFork=Integer.parseInt(blockchainName.substring(dash+1));
        if (parsedFork < 1 || parsedFork > 999) throw new IllegalArgumentException("forkNumber must be 1..999");
        // Runtime-ключ цепочки всегда нормализован. Исходное написание
        // зарегистрированного login хранится отдельно в user_identity_current.
        this.login=blockchainName.substring(0,dash).trim().toLowerCase(Locale.ROOT);
        this.forkNumber=parsedFork;
    }
    public int getForkNumber() { return forkNumber; }
    public void setForkNumber(int forkNumber) { if (forkNumber < 1 || forkNumber > 999) throw new IllegalArgumentException("forkNumber must be 1..999"); this.forkNumber = forkNumber; }

    public String getLogin() { return login; }
    public void setLogin(String login) {
        this.login = login == null ? null : login.trim().toLowerCase(Locale.ROOT);
    }

    public String getBlockchainKey() { return blockchainKey; }
    public void setBlockchainKey(String blockchainKey) { this.blockchainKey = blockchainKey; }

    public byte[] getBlockchainKeyBytes() {
        if (blockchainKey == null) return null;
        String s = blockchainKey.trim();
        if (s.isEmpty()) return null;
        try {
            byte[] b = Base64.getDecoder().decode(s);
            return (b != null && b.length == 32) ? b : null;
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    public long getSizeLimit() { return sizeLimit; }
    public void setSizeLimit(long sizeLimit) { this.sizeLimit = sizeLimit; }

    public long getFileSizeBytes() { return fileSizeBytes; }
    public void setFileSizeBytes(long fileSizeBytes) { this.fileSizeBytes = fileSizeBytes; }

    public int getLastBlockNumber() { return lastBlockNumber; }
    public void setLastBlockNumber(int lastBlockNumber) { this.lastBlockNumber = lastBlockNumber; }

    public byte[] getLastBlockHash() { return lastBlockHash; }
    public void setLastBlockHash(byte[] lastBlockHash) { this.lastBlockHash = lastBlockHash; }

    public long getUpdatedAtMs() { return updatedAtMs; }
    public void setUpdatedAtMs(long updatedAtMs) { this.updatedAtMs = updatedAtMs; }
}
