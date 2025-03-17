package org.secretflow.secretpad.common.constant;

import lombok.Getter;

import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * PSI Job Constants
 *
 * @author yangfangfan
 * @date 2025/3/10
 */
public class PsiJobConstants {

    /**
     * 数据表类型枚举
     */
    public enum DatatableTypeEnum {
        IO_TYPE_FILE_CSV
    }

    /**
     * PSI角色枚举
     */
    public enum RoleEnum {
        ROLE_RECEIVER,
        ROLE_SENDER
    }

    /**
     * 高级连接类型枚举
     */
    @Getter
    public enum JoinTypeEnum {
        INNER_JOIN("inner_join"),
        LEFT_JOIN("left_join"),
        RIGHT_JOIN("right_join"),
        FULL_JOIN("full_join"),
        DIFFERENCE("difference");

        private final String value;

        JoinTypeEnum(String value) {
            this.value = value;
        }

        public static final Set<String> VALUES = 
            Arrays.stream(values()).map(JoinTypeEnum::getValue).collect(Collectors.toSet());
            
        public static boolean isValid(String value) {
            return value != null && VALUES.contains(value);
        }
    }

    /**
     * PSI协议枚举
     */
    @Getter
    public enum ProtocolEnum {
        PROTOCOL_ECDH("PROTOCOL_ECDH"),
        PROTOCOL_KKRT("PROTOCOL_KKRT"),
        PROTOCOL_RR22("PROTOCOL_RR22");

        private final String value;

        ProtocolEnum(String value) {
            this.value = value;
        }
        
        public static final Set<String> VALUES = 
            Arrays.stream(values()).map(ProtocolEnum::getValue).collect(Collectors.toSet());
            
        public static boolean isValid(String value) {
            return value != null && VALUES.contains(value);
        }
    }

    /**
     * ECDH曲线类型枚举
     */
    @Getter
    public enum CurveTypeEnum {
        CURVE_25519("CURVE_25519"),
        CURVE_FOURQ("CURVE_FOURQ"),
        CURVE_SM2("CURVE_SM2"),
        CURVE_SECP256K1("CURVE_SECP256K1"),
        CURVE_25519_ELLIGATOR2("CURVE_25519_ELLIGATOR2");

        private final String value;

        CurveTypeEnum(String value) {
            this.value = value;
        }
        
        public static final Set<String> VALUES = 
            Arrays.stream(values()).map(CurveTypeEnum::getValue).collect(Collectors.toSet());
            
        public static boolean isValid(String value) {
            return value != null && VALUES.contains(value);
        }
    }

    // 默认配置常量
    public static final String BUCKET_SIZE = "1048576";
    public static final String RECV_TIMEOUT_MS = "30";
    public static final String HTTP_TIMEOUT_MS = "30";
    
    // 必需的属性路径列表
    public static final Set<String> REQUIRED_ATTR_PATHS = Set.of(
        "input/input_ds1/keys", 
        "input/input_ds2/keys", 
        "protocol",
        "receiver_parties"
    );
    
    // 特定协议相关的必需属性路径
    public static final Set<String> REQUIRED_ECDH_ATTR_PATHS = Set.of(
        "protocol/PROTOCOL_ECDH"
    );
}
