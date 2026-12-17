package shine.db.entities;

import java.util.EnumSet;
import java.util.Set;

/**
 * Состояния серверной машины смены ключей.
 *
 * NONE используется только в solana_user_pda_current.rotation_status.
 * COMPLETE/ABORTED остаются в истории key_rotation_sessions, после чего
 * пользователь снова получает rotation_status=NONE.
 */
public enum KeyRotationStatus {
    NONE,
    COPYING_CHAIN,
    CHAIN_READY,
    ROTATING_PDA,
    PDA_ROTATED,
    REBUILDING_SERVER,
    WALLET_MIGRATION,
    MESSAGE_MIGRATION,
    FINALIZING,
    COMPLETE,
    ABORTED;

    public boolean isTerminalSessionStatus() {
        return this == COMPLETE || this == ABORTED;
    }

    public boolean isUserActiveStatus() {
        return this != NONE && !isTerminalSessionStatus();
    }

    /**
     * Допустимые переходы одной ротации.
     * Abort сознательно разрешён только до начала ROTATING_PDA: после отправки
     * Solana-транзакции нельзя надёжно знать, не будет ли она подтверждена позже.
     */
    public boolean canTransitionTo(KeyRotationStatus next) {
        if (next == null) return false;
        return switch (this) {
            case COPYING_CHAIN -> EnumSet.of(CHAIN_READY, ABORTED).contains(next);
            case CHAIN_READY -> EnumSet.of(ROTATING_PDA, ABORTED).contains(next);
            case ROTATING_PDA -> next == PDA_ROTATED;
            case PDA_ROTATED -> next == REBUILDING_SERVER;
            case REBUILDING_SERVER -> next == WALLET_MIGRATION;
            case WALLET_MIGRATION -> next == MESSAGE_MIGRATION;
            case MESSAGE_MIGRATION -> next == FINALIZING;
            case FINALIZING -> next == COMPLETE;
            case NONE, COMPLETE, ABORTED -> false;
        };
    }

    public static Set<KeyRotationStatus> activeStatuses() {
        return EnumSet.of(
                COPYING_CHAIN,
                CHAIN_READY,
                ROTATING_PDA,
                PDA_ROTATED,
                REBUILDING_SERVER,
                WALLET_MIGRATION,
                MESSAGE_MIGRATION,
                FINALIZING
        );
    }

    /** Статус, который должен храниться у пользователя для данной session-state. */
    public KeyRotationStatus userStatus() {
        return isTerminalSessionStatus() ? NONE : this;
    }
}
