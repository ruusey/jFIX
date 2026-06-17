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
@FixMessageType(Fix.MSG_RESEND_REQUEST)
public class ResendRequestMessage extends FixMessage {
    @FixField(tag = Fix.TAG_BEGIN_SEQ_NO, required = true)
    private int beginSeqNo;

    /** 0 means "everything from BeginSeqNo onward". */
    @FixField(tag = Fix.TAG_END_SEQ_NO, required = true)
    private int endSeqNo;
}
