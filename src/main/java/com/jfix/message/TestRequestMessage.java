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
@FixMessageType(Fix.MSG_TEST_REQUEST)
public class TestRequestMessage extends FixMessage {
    @FixField(tag = Fix.TAG_TEST_REQ_ID, required = true)
    private String testReqId;
}
