package shine.db.entities;

/**
 * Запись блока (таблица blocks) — обновлённая модель под новый формат.
 *
 * Храним:
 *  - login + fork_number (physical fork identity; bch_name is derived only for display/API)
 *  - block_number (глобальный номер в этой цепочке)
 *  - block_bytes (контейнер двух оригинальных подписанных ANS-104)
 *  - block_hash (32 байта вычисленный SHA-256(CORE payload))
 *  - block_signature (64 байта, подпись CORE)
 *
 * Опционально:
 *  - line_code / prev_line_number / prev_line_hash / this_line_number
 *
 * Плюс поля индексации:
 *  - msg_type / msg_sub_type
 *  - to_* (если есть target)
 *  - edited_by_block_number (для TEXT_EDIT_POST / TEXT_EDIT_REPLY)
 */
public class BlockEntry {

    private String login;
    private int forkNumber;

    private int blockNumber;

    private int msgType;
    private int msgSubType;

    private byte[] blockBytes;

    private String toLogin;
    private Integer toForkNumber;
    private Integer toBlockNumber;
    private byte[] toBlockHash;

    private byte[] blockHash;
    private byte[] blockSignature;
    private byte[] dataItemId;
    private boolean arweavePublishPending;
    private Long arweavePublishedAtMs;

    private Integer editedByBlockNumber;

    // NEW:
    private Integer lineCode;

    private Integer prevLineNumber;
    private byte[] prevLineHash;
    private Integer thisLineNumber;

    public BlockEntry() {}

    public String getLogin() { return login; }
    public void setLogin(String login) { this.login = login; }

    public int getForkNumber() { return forkNumber; }
    public void setForkNumber(int forkNumber) { if (forkNumber < 1 || forkNumber > 999) throw new IllegalArgumentException("forkNumber must be 1..999"); this.forkNumber = forkNumber; }

    /** Compatibility/display helper. DB does not store bch_name anymore. */
    public String getBchName() {
        if (login == null || login.isBlank() || forkNumber < 1 || forkNumber > 999) return null;
        return login + "-" + String.format("%03d", forkNumber);
    }

    public int getBlockNumber() { return blockNumber; }
    public void setBlockNumber(int blockNumber) { this.blockNumber = blockNumber; }

    public int getMsgType() { return msgType; }
    public void setMsgType(int msgType) { this.msgType = msgType; }

    public int getMsgSubType() { return msgSubType; }
    public void setMsgSubType(int msgSubType) { this.msgSubType = msgSubType; }

    public byte[] getBlockBytes() { return blockBytes; }
    public void setBlockBytes(byte[] blockBytes) { this.blockBytes = blockBytes; }

    public String getToLogin() { return toLogin; }
    public void setToLogin(String toLogin) { this.toLogin = toLogin; }

    /** Derived historical display value only; never part of target identity. */
    public String getToBchName() {
        if (toLogin == null || toLogin.isBlank() || toForkNumber == null || toForkNumber < 1 || toForkNumber > 999) return null;
        return toLogin + "-" + String.format("%03d", toForkNumber);
    }

    public Integer getToForkNumber() { return toForkNumber; }
    public void setToForkNumber(Integer toForkNumber) { if (toForkNumber != null && (toForkNumber < 1 || toForkNumber > 999)) throw new IllegalArgumentException("toForkNumber must be 1..999"); this.toForkNumber = toForkNumber; }

    public Integer getToBlockNumber() { return toBlockNumber; }
    public void setToBlockNumber(Integer toBlockNumber) { this.toBlockNumber = toBlockNumber; }

    public byte[] getToBlockHash() { return toBlockHash; }
    public void setToBlockHash(byte[] toBlockHash) { this.toBlockHash = toBlockHash; }

    public byte[] getBlockHash() { return blockHash; }
    public void setBlockHash(byte[] blockHash) { this.blockHash = blockHash; }

    public byte[] getBlockSignature() { return blockSignature; }
    public void setBlockSignature(byte[] blockSignature) { this.blockSignature = blockSignature; }

    public byte[] getDataItemId() { return dataItemId; }
    public void setDataItemId(byte[] dataItemId) { this.dataItemId = dataItemId; }
    public boolean isArweavePublishPending() { return arweavePublishPending; }
    public void setArweavePublishPending(boolean arweavePublishPending) { this.arweavePublishPending = arweavePublishPending; }
    public Long getArweavePublishedAtMs() { return arweavePublishedAtMs; }
    public void setArweavePublishedAtMs(Long arweavePublishedAtMs) { this.arweavePublishedAtMs = arweavePublishedAtMs; }

    public Integer getEditedByBlockNumber() { return editedByBlockNumber; }
    public void setEditedByBlockNumber(Integer editedByBlockNumber) { this.editedByBlockNumber = editedByBlockNumber; }

    // NEW:
    public Integer getLineCode() { return lineCode; }
    public void setLineCode(Integer lineCode) { this.lineCode = lineCode; }

    public Integer getPrevLineNumber() { return prevLineNumber; }
    public void setPrevLineNumber(Integer prevLineNumber) { this.prevLineNumber = prevLineNumber; }

    public byte[] getPrevLineHash() { return prevLineHash; }
    public void setPrevLineHash(byte[] prevLineHash) { this.prevLineHash = prevLineHash; }

    public Integer getThisLineNumber() { return thisLineNumber; }
    public void setThisLineNumber(Integer thisLineNumber) { this.thisLineNumber = thisLineNumber; }
}
