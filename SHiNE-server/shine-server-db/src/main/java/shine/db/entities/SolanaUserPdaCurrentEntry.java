package shine.db.entities;

/**
 * Минимальный срез текущей записи пользователя из PostgreSQL sync-таблицы.
 *
 * Источник: solana_user_pda_current
 */
public final class SolanaUserPdaCurrentEntry {

    private String login;
    private String blockchainName;
    private String blockchainKey;
    private long paidLimitBytes;

    public String getLogin() {
        return login;
    }

    public void setLogin(String login) {
        this.login = login;
    }

    public String getBlockchainName() {
        return blockchainName;
    }

    public void setBlockchainName(String blockchainName) {
        this.blockchainName = blockchainName;
    }

    public String getBlockchainKey() {
        return blockchainKey;
    }

    public void setBlockchainKey(String blockchainKey) {
        this.blockchainKey = blockchainKey;
    }

    public long getPaidLimitBytes() {
        return paidLimitBytes;
    }

    public void setPaidLimitBytes(long paidLimitBytes) {
        this.paidLimitBytes = paidLimitBytes;
    }
}
