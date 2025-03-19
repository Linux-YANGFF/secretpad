package org.secretflow.secretpad.service.model.psi;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * PSI节点定义信息类
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PsiNodeInfo {
    /**
     * 节点代码名称
     */
    private String codeName;
    
    /**
     * 节点定义信息
     */
    private NodeDef nodeDef;
    
    /**
     * 参与方信息
     */
    private List<Party> parties;
    
    /**
     * 参与方节点信息
     */
    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Party {
        /**
         * 节点ID
         */
        private String nodeId;
        
        /**
         * 节点名称
         */
        private String nodeName;
    }
    
    /**
     * 节点定义类
     */
    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class NodeDef {
        /**
         * 属性路径列表
         */
        private List<String> attrPaths;
        
        /**
         * 属性值列表
         */
        private List<Attr> attrs;
        
        /**
         * 域
         */
        private String domain;
        
        /**
         * 名称
         */
        private String name;
        
        /**
         * 版本
         */
        private String version;
    }
    
    /**
     * 属性值类
     */
    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Attr {
        /**
         * 字符串列表值
         */
        private List<String> ss;
        
        /**
         * 字符串值
         */
        private String s;
        
        /**
         * 布尔值
         */
        private Boolean b;
        
        /**
         * 是否为NA，字段名调整为匹配protobuf定义
         */
        private Boolean isNa;
    }
} 