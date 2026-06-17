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
@FixMessageType(Fix.MSG_HEARTBEAT)
public class HeartbeatMessage extends FixMessage {
    /** Present only when the heartbeat answers a TestRequest. */
    @FixField(tag = Fix.TAG_TEST_REQ_ID)
    private String testReqId;
}
