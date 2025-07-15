package org.secretflow.secretpad.persistence.model;

import lombok.Getter;

/**
 * 通用任务状态枚举
 * 适用于PSI、匿踪查询、联合预测等多种任务类型
 */
@Getter
public enum CommonJobStatusEnum {
    
    /**
     * 等待参与方审核
     */
    PENDING_APPROVAL("PendingApproval", "等待审核"),

    /**
     * 同意任务
     */
    APPROVE("Approve", "同意"),

    PENDING("Pending", "等待执行"),

    /**
     * 已创建
     */
    CREATED("Created", "已创建"),
    
    /**
     * 运行中
     */
    RUNNING("Running", "运行中"),


    /**
     * Stopped
     */
    STOPPED("Stopped", "已停止"),

    
    /**
     * 已暂停
     */
    PAUSED("Paused", "已暂停"),
    
    /**
     * 已超时
     */
    TIMEOUT("Timeout", "已超时"),
    
    /**
     * 已取消
     */
    CANCELED("Canceled", "已取消"),
    
    /**
     * 已拒绝
     */
    REJECTED("Rejected", "已拒绝"),
    
    /**
     * 已删除
     */
    DELETED("Deleted", "已删除"),

    /**
     * 已成功
     */
    SUCCEED("Succeed", "成功"),
    
    /**
     * 已失败
     */
    FAILED("Failed", "失败"),

    /**
     * 未找到
     */
    NOT_FOUND("NotFound", "未找到"),
    
    /**
     * 联合预测隐私求交阶段已完成
     * 表示联合预测任务的PSI阶段已成功完成，可以进入下一阶段的训练
     */
    FI_PSI_COMPLETED("FiPsiCompleted", "隐私求交已完成"),
    
    /**
     * 联合预测推理阶段运行中
     * 表示联合预测任务的推理阶段正在运行
     */
    FI_PREDICTION_RUNNING("FiPredictionRunning", "推理运行中");
    
    private final String code;
    private final String displayName;
    
    CommonJobStatusEnum(String code, String displayName) {
        this.code = code;
        this.displayName = displayName;
    }
    
    /**
     * 将Kuscia任务状态转换为内部状态
     */
    public static CommonJobStatusEnum fromKusciaJobStatus(String kusciaStatus) {
        switch (kusciaStatus) {
            case "Succeeded":
                return SUCCEED;
            case "Failed":
                return FAILED;
            case "Cancelled":
                return CANCELED;
            case "Running":
                return RUNNING;
            case "AwaitingApproval":
                return PENDING_APPROVAL;
            case "ApprovalReject":
                return REJECTED;
            default:
                return RUNNING;
        }
    }
    
    /**
     * 检查任务是否处于最终状态
     */
    public static boolean isFinalStatus(CommonJobStatusEnum status) {
        return SUCCEED == status || CANCELED == status || 
               REJECTED == status || FAILED == status || TIMEOUT == status ||
               FI_PSI_COMPLETED == status;
    }
    
    /**
     * 检查任务是否处于最终状态
     */
    public static boolean isFinalStatus(String statusName) {
        try {
            CommonJobStatusEnum status = CommonJobStatusEnum.valueOf(statusName);
            return isFinalStatus(status);
        } catch (IllegalArgumentException e) {
            return false;
        }
    }
} 