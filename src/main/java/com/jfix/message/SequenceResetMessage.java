package com.jfix.message;

import com.jfix.core.FixField;
import com.jfix.core.FixMessage;
import com.jfix.core.FixMessageType;
import com.jfix.protocol.Fix;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * SequenceReset (35=4). GapFillFlag=Y replays a gap as administrative fill;
 * GapFillFlag=N (or absent) is a hard reset of the expected inbound sequence to
 * NewSeqNo, processed even when it doesn't match the current expectation.
 */
@Getter
@Setter
@NoArgsConstructor
@FixMessageType(Fix.MSG_SEQUENCE_RESET)
public class SequenceResetMessage extends FixMessage {
    @FixField(tag = Fix.TAG_NEW_SEQ_NO, required = true)
    private int newSeqNo;

    @FixField(tag = Fix.TAG_GAP_FILL_FLAG)
    private boolean gapFill;
}
