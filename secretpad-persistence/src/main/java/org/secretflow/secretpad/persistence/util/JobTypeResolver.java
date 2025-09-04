package org.secretflow.secretpad.persistence.util;

import org.secretflow.secretpad.persistence.entity.FiProjectJobDO;
import org.secretflow.secretpad.persistence.entity.PsiProjectJobDO;
import org.secretflow.secretpad.persistence.repository.FiProjectJobRepository;
import org.secretflow.secretpad.persistence.repository.PsiProjectJobRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;

/**
 * Utility class for resolving job types and retrieving job information
 * Centralizes the logic for determining whether a job is PSI or FI type
 */
@Component
public class JobTypeResolver {

    @Autowired
    private PsiProjectJobRepository psiProjectJobRepository;

    @Autowired
    private FiProjectJobRepository fiProjectJobRepository;

    /**
     * Strategy interface for job operations
     */
    private interface JobStrategy<T> {
        Optional<T> findByJobId(String jobId);
        JobType getJobType();
    }

    /**
     * PSI job strategy implementation
     */
    private final JobStrategy<PsiProjectJobDO> psiStrategy = new JobStrategy<PsiProjectJobDO>() {
        @Override
        public Optional<PsiProjectJobDO> findByJobId(String jobId) {
            return psiProjectJobRepository.findByJobId(jobId);
        }

        @Override
        public JobType getJobType() {
            return JobType.PSI;
        }
    };

    /**
     * FI job strategy implementation
     */
    private final JobStrategy<FiProjectJobDO> fiStrategy = new JobStrategy<FiProjectJobDO>() {
        @Override
        public Optional<FiProjectJobDO> findByJobId(String jobId) {
            return fiProjectJobRepository.findByJobId(jobId);
        }

        @Override
        public JobType getJobType() {
            return JobType.FI;
        }
    };



    /**
     * Enum representing different job types
     */
    public enum JobType {
        PSI, FI, UNKNOWN
    }

    /**
     * Data class containing job information
     */
    public static class JobInfo {
        private final JobType jobType;
        private final PsiProjectJobDO psiJob;
        private final FiProjectJobDO fiJob;

        public JobInfo(JobType jobType, PsiProjectJobDO psiJob, FiProjectJobDO fiJob) {
            this.jobType = jobType;
            this.psiJob = psiJob;
            this.fiJob = fiJob;
        }

        public JobType getJobType() {
            return jobType;
        }

        public PsiProjectJobDO getPsiJob() {
            return psiJob;
        }

        public FiProjectJobDO getFiJob() {
            return fiJob;
        }

        public String getJobId() {
            if (psiJob != null) {
                return psiJob.getUpk().getJobId();
            } else if (fiJob != null) {
                return fiJob.getUpk().getJobId();
            }
            return null;
        }

        public String getProjectId() {
            if (psiJob != null) {
                return psiJob.getUpk().getProjectId();
            } else if (fiJob != null) {
                return fiJob.getUpk().getProjectId();
            }
            return null;
        }
    }

    /**
     * Determine the job type based on jobId
     * @param jobId the job identifier
     * @return JobType enum value
     */
    public JobType determineJobType(String jobId) {
        return getJobInfo(jobId).getJobType();
    }

    /**
     * Get complete job information including type and entity
     * @param jobId the job identifier
     * @return JobInfo containing job type and entity data
     */
    public JobInfo getJobInfo(String jobId) {
        Optional<PsiProjectJobDO> psiJob = psiStrategy.findByJobId(jobId);
        if (psiJob.isPresent()) {
            return new JobInfo(JobType.PSI, psiJob.get(), null);
        }

        Optional<FiProjectJobDO> fiJob = fiStrategy.findByJobId(jobId);
        if (fiJob.isPresent()) {
            return new JobInfo(JobType.FI, null, fiJob.get());
        }

        return new JobInfo(JobType.UNKNOWN, null, null);
    }

    /**
     * Get job name by jobId
     * @param jobId the job identifier
     * @return job name or null if not found
     */
    public String getJobName(String jobId) {
        return executeJobOperation(jobId, 
            psiJob -> psiJob.getName(),
            fiJob -> fiJob.getName());
    }

    /**
     * Check if job exists and is not deleted
     * @param jobId the job identifier
     * @return true if job exists and is not deleted, false otherwise
     */
    public boolean checkJobExists(String jobId) {
        Boolean result = executeJobOperation(jobId,
            psiJob -> !psiJob.getIsDeleted(),
            fiJob -> !fiJob.getIsDeleted());
        return result != null && result;
    }

    /**
     * Get job status by jobId
     * @param jobId the job identifier
     * @return job status or null if not found
     */
    public String getJobStatus(String jobId) {
        return executeJobOperation(jobId,
            psiJob -> psiJob.getStatus(),
            fiJob -> fiJob.getStatus());
    }

    /**
     * Get job node IDs by jobId
     * @param jobId the job identifier
     * @return list of node IDs or empty list if not found
     */
    public List<String> getJobNodeIds(String jobId) {
        List<String> result = executeJobOperation(jobId,
            psiJob -> psiJob.getNodeIds(),
            fiJob -> fiJob.getNodeIdsFromParties());
        return result != null ? result : new ArrayList<>();
    }

    /**
     * Get job node ID by jobId (returns the first node ID)
     * @param jobId the job identifier
     * @return node ID or null if not found
     */
    public String getJobNodeId(String jobId) {
        return executeJobOperation(jobId,
            psiJob -> psiJob.getInitiatorNodeId(),
            fiJob -> fiJob.getInitiatorNodeIdFromParties());
    }

    /**
     * Execute job operation with strategy pattern
     * @param jobId the job identifier
     * @param psiOperation operation to execute on PSI job
     * @param fiOperation operation to execute on FI job
     * @param <T> return type
     * @return operation result or null if job not found
     */
    private <T> T executeJobOperation(String jobId, 
                                     Function<PsiProjectJobDO, T> psiOperation,
                                     Function<FiProjectJobDO, T> fiOperation) {
        Optional<PsiProjectJobDO> psiJob = psiStrategy.findByJobId(jobId);
        if (psiJob.isPresent()) {
            return psiOperation.apply(psiJob.get());
        }

        Optional<FiProjectJobDO> fiJob = fiStrategy.findByJobId(jobId);
        if (fiJob.isPresent()) {
            return fiOperation.apply(fiJob.get());
        }

        return null;
    }
}