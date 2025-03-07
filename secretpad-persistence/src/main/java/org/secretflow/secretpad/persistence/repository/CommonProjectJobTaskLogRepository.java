package org.secretflow.secretpad.persistence.repository;

import org.secretflow.secretpad.persistence.entity.CommonProjectJobTaskLogDO;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface CommonProjectJobTaskLogRepository extends JpaRepository<CommonProjectJobTaskLogDO, Long> {
    
    List<CommonProjectJobTaskLogDO> findByJobIdOrderByGmtCreateAsc(String jobId);
} 