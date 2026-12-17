package server.logic.ws_protocol.JSON.handlers.blockchain.Net_AddBlock_Handler_utils;

import blockchain.body.BodyHasLine;
import shine.db.entities.BlockEntry;
import java.util.Arrays;

/** Вычисляет прежний SQL ordinal из уже найденного канонического хвоста. */
public final class LineContinuity {
    private LineContinuity() {}

    public record Result(String error, Integer sequence) {
        public static Result rejected(String error) { return new Result(error, null); }
    }

    public static Result resolve(BodyHasLine line, int rootNumber, int firstSequence,
                                 BlockEntry root, BlockEntry tail) {
        if (root == null) return Result.rejected("line_root_not_found");
        if (tail != null && (tail.getThisLineNumber() == null || tail.getThisLineNumber() < firstSequence
                || tail.getThisLineNumber() == Integer.MAX_VALUE)) return Result.rejected("bad_line_state");
        int expectedNumber = tail == null ? rootNumber : tail.getBlockNumber();
        byte[] expectedHash = (tail == null ? root : tail).getBlockHash();
        int sequence = tail == null ? firstSequence : tail.getThisLineNumber() + 1;
        if (expectedHash == null || expectedHash.length != 32) return Result.rejected("bad_line_state");
        if (line.prevLineBlockGlobalNumber() != expectedNumber) return Result.rejected("bad_prev_line_number");
        if (!Arrays.equals(expectedHash, line.prevLineBlockHash32())) return Result.rejected("bad_prev_line_hash");
        return new Result(null, sequence);
    }
}
