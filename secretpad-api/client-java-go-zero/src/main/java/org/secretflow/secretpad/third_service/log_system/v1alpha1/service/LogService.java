package org.secretflow.secretpad.third_service.log_system.v1alpha1.service;

import org.secretflow.secretpad.third_service.log_system.v1alpha1.goapi.*;
import org.secretflow.v1alpha1.log.WriteAdminLogResponse;
import org.secretflow.v1alpha1.log.WriteSysLogResponse;

public interface LogService {

    /**
     * Queries admin logs based on specified criteria.
     *
     * @param request Query parameters for admin logs.
     * @return Response containing admin log entries and total count.
     */
    QueryAdminLogsResponse queryAdminLogs(QueryAdminLogsRequest request);

    /**
     * Queries system logs based on specified criteria.
     *
     * @param request Query parameters for system logs.
     * @return Response containing system log entries and total count.
     */
    QuerySysLogsResponse querySysLogs(QuerySysLogsRequest request);

    /**
     * Writes a batch of admin log entries.
     *
     * @param request Request containing admin log entries to write.
     * @return gRPC WriteLogResponse indicating status.
     */
    WriteAdminLogResponse writeAdminLogs(WriteAdminLogRequest request);

    /**
     * Writes a batch of system log entries (limited fields as required by SecretPad).
     *
     * @param request Request containing system log entries to write.
     * @return gRPC WriteLogResponse indicating status.
     */
    WriteSysLogResponse writeSysLogs(WriteSysLogRequest request);
}
 

