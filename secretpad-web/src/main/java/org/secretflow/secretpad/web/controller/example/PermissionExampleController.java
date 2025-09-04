/*
 * Copyright 2023 Ant Group Co., Ltd.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *   http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package org.secretflow.secretpad.web.controller.example;

import org.secretflow.secretpad.common.annotation.resource.ApiResource;
import org.secretflow.secretpad.common.util.JsonUtils;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.Map;

/**
 * 权限控制示例Controller
 * 演示如何使用新的API级别权限控制功能
 *
 * @author secretpad
 * @date 2024/01/01
 */
@Slf4j
@RestController
@RequestMapping("/api/v1alpha1/permission-example")
@Tag(name = "PermissionExampleController", description = "权限控制示例接口")
public class PermissionExampleController {
    
    /**
     * 查询数据示例 - 只读操作
     * 使用明确的只读操作类型
     */
    @PostMapping("/data/list")
    @Operation(summary = "查询数据列表")
    @ApiResource(code = "DATA_LIST")
    public Object listData(@RequestBody Map<String, Object> request) {
        log.info("执行数据查询操作: {}", JsonUtils.toJSONString(request));
        
        Map<String, Object> response = new HashMap<>();
        response.put("success", true);
        response.put("message", "数据查询成功");
        response.put("data", "这是一个只读操作，只有具备读权限的用户才能访问");
        
        return response;
    }
    
    /**
     * 创建数据示例 - 写操作
     * 使用明确的写操作类型
     */
    @PostMapping("/data/create")
    @Operation(summary = "创建数据")
    @ApiResource(code = "DATA_CREATE")
    public Object createData(@RequestBody Map<String, Object> request) {
        log.info("执行数据创建操作: {}", JsonUtils.toJSONString(request));
        
        Map<String, Object> response = new HashMap<>();
        response.put("success", true);
        response.put("message", "数据创建成功");
        response.put("data", "这是一个写操作，只有具备写权限的用户才能访问");
        
        return response;
    }
    
    /**
     * 自动推断操作类型示例
     * 启用自动推断，系统会根据HTTP方法和方法名自动判断操作类型
     */
    @GetMapping("/data/get")
    @Operation(summary = "获取数据详情")
    @ApiResource(code = "DATA_GET")
    public Object getData(@RequestParam String id) {
        log.info("执行数据获取操作，ID: {}", id);
        
        Map<String, Object> response = new HashMap<>();
        response.put("success", true);
        response.put("message", "数据获取成功");
        response.put("data", "GET方法会被自动推断为读操作");
        
        return response;
    }
    
    /**
     * 删除数据示例
     * 启用自动推断，DELETE方法会被自动识别为写操作
     */
    @DeleteMapping("/data/delete")
    @Operation(summary = "删除数据")
    @ApiResource(code = "DATA_DELETE")
    public Object deleteData(@RequestParam String id) {
        log.info("执行数据删除操作，ID: {}", id);
        
        Map<String, Object> response = new HashMap<>();
        response.put("success", true);
        response.put("message", "数据删除成功");
        response.put("data", "DELETE方法会被自动推断为写操作");
        
        return response;
    }
    
    /**
     * 配置优先级示例
     * 即使使用POST方法，但由于在ApiPermissionConfig中配置为只读，会被识别为读操作
     */
    @PostMapping("/user/list")
    @Operation(summary = "查询用户列表")
    @ApiResource(code = "USER_LIST")
    public Object listUsers(@RequestBody Map<String, Object> request) {
        log.info("执行用户查询操作: {}", JsonUtils.toJSONString(request));
        
        Map<String, Object> response = new HashMap<>();
        response.put("success", true);
        response.put("message", "用户查询成功");
        response.put("data", "虽然是POST方法，但配置中定义为只读操作");
        
        return response;
    }
}