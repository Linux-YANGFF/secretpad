package org.secretflow.secretpad.common.errorcode;

/**
 * Psi job error code
 *
 * @author yangfangfan
 * @date 2025/03/09
 */
public enum PsiJobErrorCode implements ErrorCode {
    /**
     * 数据表不存在
     */
    DATA_TABLE_NOT_FOUND(202111901),
    /**
     * PSI节点定义错误
     */
    INVALID_PSI_NODE_DEF(202111902),
    /**
     * 数据表未授权
     */
    DATA_TABLE_NOT_AUTHORIZED(202111903),
    /**
     * 数据表配置错误
     */
    INVALID_DATA_TABLE_CONFIG(202111904),
    /**
     * PSI任务创建失败
     */
    PSI_JOB_CREATE_ERROR(202011810),
    /**
     * PSI任务不存在
     */
    PSI_JOB_NOT_EXISTS(202111906),
    /**
     * 任务名称已存在
     */
    DUPLICATE_JOB_NAME(202011811),
    /**
     * PSI任务状态不支持当前操作
     */
    PSI_JOB_STATUS_NOT_SUPPORT(202011812),
    /**
     * PSI不支持的部署平台类型
     */
    PSI_UNSUPPORTED_PLATFORM(202011813),

    ;
    
    private final int code;

    PsiJobErrorCode(final int code) {
        this.code = code;
    }

   @Override
    public String getMessageKey() {
        return "psi_job." + this.name();
    }

    @Override
    public Integer getCode() {
        return code;
    }
}

