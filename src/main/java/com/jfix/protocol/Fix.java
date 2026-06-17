package com.jfix.protocol;

import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;

/**
 * FIX 4.2 wire constants, standard tag numbers and message types.
 *
 * The analog of NetConstants in the OpenRealm SDK: where the game protocol
 * frames with a 5-byte binary header, FIX frames as SOH-delimited tag=value
 * pairs bracketed by BeginString(8) and CheckSum(10).
 */
public final class Fix {

    /** Field delimiter. Real FIX uses the non-printable SOH control byte (0x01), not a pipe. */
    public static final char SOH = (char) 0x01;
    public static final String BEGIN_STRING = "FIX.4.2";

    /** "10=NNN" + SOH is always 7 bytes — the checksum is a fixed 3-digit value. */
    public static final int CHECKSUM_FIELD_LENGTH = 7;

    // Standard header / trailer tags
    public static final int TAG_BEGIN_STRING = 8;
    public static final int TAG_BODY_LENGTH = 9;
    public static final int TAG_MSG_TYPE = 35;
    public static final int TAG_SENDER_COMP_ID = 49;
    public static final int TAG_TARGET_COMP_ID = 56;
    public static final int TAG_MSG_SEQ_NUM = 34;
    public static final int TAG_POSS_DUP_FLAG = 43;
    public static final int TAG_SENDING_TIME = 52;
    public static final int TAG_CHECK_SUM = 10;

    // Session-level body tags
    public static final int TAG_HEART_BT_INT = 108;
    public static final int TAG_TEST_REQ_ID = 112;
    public static final int TAG_ENCRYPT_METHOD = 98;
    public static final int TAG_BEGIN_SEQ_NO = 7;
    public static final int TAG_END_SEQ_NO = 16;
    public static final int TAG_NEW_SEQ_NO = 36;
    public static final int TAG_GAP_FILL_FLAG = 123;
    public static final int TAG_TEXT = 58;
    public static final int TAG_REF_SEQ_NUM = 45;
    public static final int TAG_REF_MSG_TYPE = 372;
    public static final int TAG_BUSINESS_REJECT_REF_ID = 379;
    public static final int TAG_BUSINESS_REJECT_REASON = 380;
    public static final int TAG_SESSION_REJECT_REASON = 373;

    // Order / execution body tags
    public static final int TAG_ACCOUNT = 1;
    public static final int TAG_HANDL_INST = 21;
    public static final int TAG_CL_ORD_ID = 11;
    public static final int TAG_ORIG_CL_ORD_ID = 41;
    public static final int TAG_SYMBOL = 55;
    public static final int TAG_SIDE = 54;
    public static final int TAG_ORDER_QTY = 38;
    public static final int TAG_ORD_TYPE = 40;
    public static final int TAG_PRICE = 44;
    public static final int TAG_TIME_IN_FORCE = 59;
    public static final int TAG_ORDER_ID = 37;
    public static final int TAG_EXEC_ID = 17;
    public static final int TAG_EXEC_TRANS_TYPE = 20;
    public static final int TAG_EXEC_TYPE = 150;
    public static final int TAG_ORD_STATUS = 39;
    public static final int TAG_ORD_REJ_REASON = 103;
    public static final int TAG_LEAVES_QTY = 151;
    public static final int TAG_CUM_QTY = 14;
    public static final int TAG_AVG_PX = 6;
    public static final int TAG_LAST_PX = 31;
    public static final int TAG_LAST_QTY = 32;
    public static final int TAG_TRANSACT_TIME = 60;
    public static final int TAG_CXL_REJ_RESPONSE_TO = 434;
    public static final int TAG_CXL_REJ_REASON = 102;

    // MsgType (tag 35) values
    public static final String MSG_HEARTBEAT = "0";
    public static final String MSG_TEST_REQUEST = "1";
    public static final String MSG_RESEND_REQUEST = "2";
    public static final String MSG_REJECT = "3";
    public static final String MSG_SEQUENCE_RESET = "4";
    public static final String MSG_LOGOUT = "5";
    public static final String MSG_LOGON = "A";
    public static final String MSG_EXECUTION_REPORT = "8";
    public static final String MSG_ORDER_CANCEL_REJECT = "9";
    public static final String MSG_NEW_ORDER_SINGLE = "D";
    public static final String MSG_ORDER_CANCEL_REQUEST = "F";
    public static final String MSG_ORDER_CANCEL_REPLACE_REQUEST = "G";
    public static final String MSG_ORDER_STATUS_REQUEST = "H";
    public static final String MSG_BUSINESS_MESSAGE_REJECT = "j";

    private static final DateTimeFormatter UTC_TIMESTAMP =
            DateTimeFormatter.ofPattern("yyyyMMdd-HH:mm:ss.SSS").withZone(ZoneOffset.UTC);

    private Fix() {
    }

    public static String now() {
        return UTC_TIMESTAMP.format(Instant.now());
    }

    /** Render a raw FIX message with the SOH delimiter swapped for '|' so it is log-readable. */
    public static String pretty(byte[] raw) {
        return new String(raw, java.nio.charset.StandardCharsets.US_ASCII).replace(SOH, '|');
    }

    public static String pretty(String raw) {
        return raw.replace(SOH, '|');
    }
}
