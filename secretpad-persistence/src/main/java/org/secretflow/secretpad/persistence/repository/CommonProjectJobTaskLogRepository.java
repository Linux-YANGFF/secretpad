package org.secretflow.secretpad.persistence.repository;

import org.secretflow.secretpad.persistence.entity.CommonProjectJobTaskLogDO;

import java.util.List;

public interface CommonProjectJobTaskLogRepository extends BaseRepository<CommonProjectJobTaskLogDO, Long> {
    
    List<CommonProjectJobTaskLogDO> findByJobIdOrderByGmtCreateAsc(String jobId);
} 