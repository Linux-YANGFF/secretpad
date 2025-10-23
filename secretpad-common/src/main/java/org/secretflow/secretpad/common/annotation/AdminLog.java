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

package org.secretflow.secretpad.common.annotation;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Admin log annotation for automatic logging
 * 
 * This annotation can be applied to service methods to automatically
 * record admin logs with specified log code and parameters.
 * 
 * Usage example:
 * <pre>
 * {@code @AdminLog(value = "PROJECT_CREATE", messageParams = {"name"})}
 * public void createProject(CreateProjectRequest request) {
 *     // Log code "PROJECT_CREATE" will be mapped to i18n message
 *     // messageParams {"name"} will extract request.name for placeholder {0}
 * }
 * </pre>
 * 
 * @author yangfangfan
 * @date 2025/01/15
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface AdminLog {
    
    /**
     * Log code identifier from AdminLogCodeConstants
     * The code will be converted to message key format (e.g., "PSI_JOB_CREATE" -> "PSI_JOB.CREATE")
     * and resolved from i18n message properties
     * 
     * @return log code string {@link org.secretflow.secretpad.common.constant.AdminLogCodeConstants}
     */
    String value();
    
    /**
     * Message parameters for template substitution
     * These parameter names will be extracted from the first method argument (request object)
     * and used to replace {0}, {1}, etc. in the i18n message template
     * 
     * Example: messageParams = {"name", "projectId"} 
     * will extract request.getName() and request.getProjectId()
     * 
     * @return array of parameter field names to extract from request object
     */
    String[] messageParams() default {};
}