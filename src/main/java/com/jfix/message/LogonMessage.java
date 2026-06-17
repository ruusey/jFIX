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
@FixMessageType(Fix.MSG_LOGON)
public class LogonMessage extends FixMessage {
    @FixField(tag = Fix.TAG_ENCRYPT_METHOD, required = true)
    private int encryptMethod = 0;

    @FixField(tag = Fix.TAG_HEART_BT_INT, required = true)
    private int heartBtInt;
}
