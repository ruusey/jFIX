package com.jfix.message;

import com.jfix.core.FixField;
import com.jfix.core.FixMessage;
import com.jfix.core.FixMessageType;
import com.jfix.protocol.Fix;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
@FixMessageType(Fix.MSG_REJECT)
public class RejectMessage extends FixMessage {
    @FixField(tag = Fix.TAG_REF_SEQ_NUM, required = true)
    private int refSeqNum;

    @FixField(tag = Fix.TAG_TEXT)
    private String text;
}
