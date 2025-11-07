# FI (Federated Inference) Architecture Refactoring

**Status**: Foundation Complete (Phase 1 ✅, Phase 2 Partial)  
**Date**: 2025-01-08  
**Version**: 1.0

---

## Executive Summary

This document describes the comprehensive refactoring of the FI (Federated Inference) task execution framework. The refactoring introduces a clean, layered architecture that separates concerns, supports multiple deployment modes, and provides better maintainability and extensibility.

### Key Achievements

✅ **Phase 1 Complete**: Core architecture foundation established  
✅ **State Machine**: Formal state transition management  
✅ **Strategy Pattern**: Deployment mode abstraction  
✅ **Stage Executors**: Template method pattern for execution flow  
✅ **Orchestrator**: Central coordination component  
✅ **PSI Refactoring**: Builder-based job configuration  

### Remaining Work

⏳ **Serving Service Split**: Break down 1462-line monolith  
⏳ **Event System**: Unified event model  
⏳ **Error Handling**: Centralized error management  
⏳ **Testing**: Unit and integration tests  
⏳ **Documentation**: Complete diagrams and guides  

---

## Architecture Overview

### Layered Architecture

```
┌─────────────────────────────────────────────────┐
│         API Layer (FiProjectJobService)          │
│         - External interface                     │
│         - Request validation                     │
└──────────────────┬──────────────────────────────┘
                   │
┌──────────────────┴──────────────────────────────┐
│    Orchestration Layer (FiJobOrchestrator)      │
│    - Flow control                                │
│    - Stage sequencing                            │
│    - Context management                          │
└──────────────────┬──────────────────────────────┘
                   │
┌──────────────────┴──────────────────────────────┐
│   Execution Layer (Stage Executors)             │
│   - PsiStageExecutor                            │
│   - ServingCreationStageExecutor                │
│   - PredictionStageExecutor                     │
└──────────────────┬──────────────────────────────┘
                   │
┌──────────────────┴──────────────────────────────┐
│  Deployment Adapter Layer (Strategy Pattern)    │
│  - P2pDeploymentStrategy                        │
│  - CentralizedDeploymentStrategy                │
└──────────────────┬──────────────────────────────┘
                   │
┌──────────────────┴──────────────────────────────┐
│     Infrastructure Layer                         │
│     - Repositories                               │
│     - Kuscia integration                         │
│     - External services                          │
└─────────────────────────────────────────────────┘
```

---

## Core Components

### 1. State Machine (`FiJobStateMachine`)

**Location**: `service/fi/state/FiJobStateMachine.java`

**Purpose**: Manages job state transitions and validates state changes

**Key Features**:
- Enforces valid state transitions
- Prevents invalid state changes
- Maps states to execution stages
- Distinguishes terminal vs intermediate states

**State Flow**:
```
PENDING_APPROVAL → APPROVED → RUNNING → PSI_COMPLETED 
→ SERVING_CREATING → SERVING_READY → PREDICTING → SUCCEED

Error exits: → FAILED / STOPPED / CANCELED / REJECTED
```

**Usage Example**:
```java
@Autowired
private FiJobStateMachine stateMachine;

// Validate transition
stateMachine.validateTransition("RUNNING", "PSI_COMPLETED");

// Check if terminal
boolean isTerminal = stateMachine.isTerminalState("SUCCEED");

// Get possible next states
Set<FiJobStatusEnum> nextStates = stateMachine.getNextStates("RUNNING");
```

---

### 2. Deployment Strategy Pattern

**Location**: `service/fi/strategy/`

**Purpose**: Abstract deployment mode differences (P2P vs Centralized)

**Key Interfaces**:
- `DeploymentStrategy`: Core strategy interface
- `P2pDeploymentStrategy`: Peer-to-peer implementation
- `CentralizedDeploymentStrategy`: Center-edge implementation
- `DeploymentStrategyFactory`: Factory for creating strategies

**Decision Matrix**:

| Stage            | P2P Mode      | Centralized (Center) | Centralized (Edge) |
|------------------|---------------|----------------------|--------------------|
| PSI              | Initiator     | -                    | Initiator          |
| Serving Creation | Initiator     | Center               | -                  |
| Prediction       | Initiator     | -                    | Initiator          |

**Usage Example**:
```java
@Autowired
private DeploymentStrategyFactory strategyFactory;

DeploymentStrategy strategy = strategyFactory.getStrategy();
boolean shouldExecute = strategy.shouldExecuteStage(job, ExecutionStage.PSI);
```

---

### 3. Stage Executors (Template Method Pattern)

**Location**: `service/fi/executor/`

**Purpose**: Encapsulate stage execution logic with consistent flow control

**Base Class**: `AbstractStageExecutor`
```java
public final StageResult execute(FiJobContext context) {
    // 1. Pre-check (hook)
    preCheck(context);
    
    // 2. Skip check (hook)
    if (shouldSkip(context)) return StageResult.skipped(...);
    
    // 3. Execute (abstract - must override)
    StageResult result = doExecute(context);
    
    // 4. Post-process (hook)
    postProcess(context, result);
    
    return result;
}
```

**Concrete Executors**:
- **PsiStageExecutor**: PSI job creation and management
- **ServingCreationStageExecutor**: Serving lifecycle (placeholder)
- **PredictionStageExecutor**: Prediction execution (placeholder)

**Extension Points**:
- `preCheck()`: Validation before execution
- `shouldSkip()`: Conditional execution
- `doExecute()`: Core logic (abstract)
- `postProcess()`: Status updates, cleanup
- `handleException()`: Error handling

---

### 4. Job Orchestrator (`FiJobOrchestrator`)

**Location**: `service/fi/orchestrator/FiJobOrchestrator.java`

**Purpose**: Coordinate multi-stage job execution

**Key Responsibilities**:
1. Load job context
2. Determine current/starting stage
3. Check execution eligibility (deployment strategy)
4. Execute stage chain
5. Handle orchestration errors

**Execution Flow**:
```java
orchestrate(jobId) {
    context = loadContext(jobId);
    stage = getCurrentStage(context);
    
    if (!shouldExecuteOnCurrentNode(context, stage)) return;
    
    while (stage != null) {
        executor = getExecutor(stage);
        result = executor.execute(context);
        
        if (!result.isSuccess() || !result.shouldContinue()) break;
        
        stage = getNextStage(stage, result);
    }
}
```

**Usage Example**:
```java
@Autowired
private FiJobOrchestrator orchestrator;

// Start from current stage
orchestrator.orchestrate(jobId);

// Start from specific stage
orchestrator.orchestrate(jobId, ExecutionStage.SERVING_CREATION);
```

---

### 5. PSI Job Config Builder

**Location**: `service/fi/converter/PsiJobConfigBuilder.java`

**Purpose**: Build Kuscia PSI job configuration using type-safe builders

**Benefits over String Templates**:
- ✅ Type safety
- ✅ Compile-time validation
- ✅ Better IDE support
- ✅ Easier to maintain
- ✅ No string escaping issues

**Usage Example**:
```java
@Autowired
private PsiJobConfigBuilder configBuilder;

Job.CreateJobRequest request = configBuilder.build(fiProjectJob);
kusciaJobManager.create(request);
```

---

### 6. Kuscia Job Manager

**Location**: `service/fi/kuscia/KusciaJobManager.java`

**Purpose**: Centralize Kuscia job operations

**Operations**:
- `exists(jobId)`: Check job existence
- `create(request)`: Create new job
- `query(jobId)`: Query job status
- `restart(jobId)`: Restart job
- `stop(jobId)`: Stop running job
- `delete(jobId)`: Delete job

**Benefits**:
- Consistent error handling
- Centralized logging
- Reusable across components

---

### 7. Synchronization Mechanisms

**Location**: `service/fi/sync/`

**Purpose**: Abstract how to wait for resource readiness

**Interfaces**:
- `SyncMechanism`: Base interface
- `PollingSync`: Active polling implementation
- `RemoteNotifySync`: Remote notification-based

**Strategy Selection**:
```java
// P2P mode: Polling for all stages
SyncMechanism sync = pollingSync;

// Centralized mode: Depends on stage and node type
SyncMechanism sync = isCenterNode() ? pollingSync : remoteNotifySync;
```

---

## Key Design Patterns Used

### 1. Template Method Pattern
**Where**: `AbstractStageExecutor`  
**Why**: Consistent execution flow with customization points

### 2. Strategy Pattern  
**Where**: `DeploymentStrategy`  
**Why**: Encapsulate deployment mode differences

### 3. Factory Pattern
**Where**: `DeploymentStrategyFactory`  
**Why**: Create appropriate strategy based on platform type

### 4. Builder Pattern
**Where**: `PsiJobConfigBuilder`, `FiJobContext`  
**Why**: Construct complex objects step-by-step

### 5. State Pattern (Implicit)
**Where**: `FiJobStateMachine`  
**Why**: Manage state transitions formally

---

## Execution Flow Examples

### P2P Mode Flow

```
User creates job
  ↓
Job status: PENDING_APPROVAL → APPROVED → RUNNING
  ↓
[Initiator Node]
FiJobOrchestrator.orchestrate(jobId)
  ↓
PsiStageExecutor.execute()
  - Check if Kuscia job exists
  - Create/restart PSI job
  - Return (async completion)
  ↓
[Kuscia completes PSI]
PsiJobSyncProcessor updates status → PSI_COMPLETED
  ↓
FiJobEventListener triggers next stage
  ↓
[Initiator Node]
ServingCreationStageExecutor.execute()
  - Create serving
  - Poll until ready
  - Status → SERVING_READY
  ↓
PredictionStageExecutor.execute()
  - Execute prediction
  - Write results
  - Status → SUCCEED
```

### Centralized Mode Flow

```
User creates job
  ↓
[Edge - Initiator]
PSI Stage (same as P2P)
  ↓
Status → PSI_COMPLETED
  ↓
[Center Node]
ServingCreationStageExecutor.execute()
  - Create serving
  - Status → SERVING_CREATING
  ↓
[Center] Serving ready → SERVING_READY
  ↓
[Edge - Initiator] (polling or notification)
PredictionStageExecutor.execute()
  - Execute prediction
  - Notify center
  - Status → SUCCEED
```

---

## Migration Strategy

### Phase 1: Foundation (✅ COMPLETE)
- State machine implementation
- Deployment strategies
- Stage executor framework
- Orchestrator
- PSI refactoring

### Phase 2: Service Refactoring (IN PROGRESS)
- Split FiServingService (1462 lines → 5 services)
- Implement ServingCreationStageExecutor
- Implement PredictionStageExecutor
- Refactor prediction engine

### Phase 3: Event System
- Unified event publisher
- Refactor event listeners
- Center-edge communication
- PsiJobSyncProcessor refactoring

### Phase 4: Error Handling
- Centralized error handler
- Resource cleanup
- Recovery manager
- Scheduled recovery tasks

### Phase 5: Integration
- Simplify FiJobExecutor
- Wire all components
- Update existing callers
- Backward compatibility

### Phase 6: Testing & Documentation
- Unit tests for core components
- Integration tests (P2P/Centralized)
- Architecture diagrams
- Migration guide

---

## Remaining Implementation Tasks

### High Priority

1. **Split FiServingService** (1462 lines)
   ```
   FiServingServiceImpl
     ↓
   ├── ServingLifecycleService (create, delete, query)
   ├── ServingConfigService (config building)
   ├── PredictionExecutionService (prediction logic)
   ├── ServingStatusService (status monitoring)
   └── CenterEdgeNotificationService (status notification)
   ```

2. **Complete ServingCreationStageExecutor**
   - Integrate with ServingLifecycleService
   - Use SyncMechanism for waiting
   - Handle idempotency

3. **Complete PredictionStageExecutor**
   - Create PredictionEngine
   - Create CsvPredictionProcessor
   - Integrate with PredictionExecutionService

4. **Error Handler**
   - Centralized error classification
   - Resource cleanup (serving, files, locks)
   - Retry logic

5. **Recovery Manager**
   - Detect stuck jobs
   - Resume from last successful stage
   - Scheduled recovery task

### Medium Priority

6. **Event System Refactoring**
   - FiJobEventPublisher
   - Refactor FiPredictionJobListener
   - Remove timer-based polling in listener

7. **PsiJobSyncProcessor Refactoring**
   - Extract handlers by job type
   - Strategy pattern for different sync logic

8. **Center-Edge Communication**
   - HTTP/gRPC communicator
   - Status notification protocol

### Low Priority

9. **Configuration Optimization**
   - FiJobConfig object model
   - Replace JSON strings with typed objects
   - JPA converters

10. **Testing**
    - Unit tests (state machine, strategies, executors)
    - Integration tests (full flows)
    - Mock frameworks setup

11. **Documentation**
    - Sequence diagrams
    - State transition diagrams
    - API documentation
    - Deployment guide

---

## Code Organization

```
secretpad-service/src/main/java/org/secretflow/secretpad/service/fi/
├── context/
│   └── FiJobContext.java                 # Execution context
├── converter/
│   └── PsiJobConfigBuilder.java          # PSI config builder
├── error/
│   ├── ErrorHandlingStrategy.java        # Error handling interface
│   └── impl/
│       └── DefaultErrorHandlingStrategy.java
├── executor/
│   ├── AbstractStageExecutor.java        # Base executor (template method)
│   ├── PsiStageExecutor.java             # ✅ Complete
│   ├── ServingCreationStageExecutor.java # ⏳ Placeholder
│   ├── PredictionStageExecutor.java      # ⏳ Placeholder
│   └── StageResult.java                  # Result wrapper
├── kuscia/
│   └── KusciaJobManager.java             # Kuscia operations
├── orchestrator/
│   └── FiJobOrchestrator.java            # ✅ Complete
├── state/
│   └── FiJobStateMachine.java            # ✅ Complete
├── strategy/
│   ├── DeploymentStrategy.java           # ✅ Strategy interface
│   ├── P2pDeploymentStrategy.java        # ✅ Complete
│   ├── CentralizedDeploymentStrategy.java # ✅ Complete
│   └── DeploymentStrategyFactory.java    # ✅ Complete
└── sync/
    ├── SyncMechanism.java                # Sync interface
    └── impl/
        ├── PollingSync.java              # ✅ Complete
        └── RemoteNotifySync.java         # ✅ Complete

secretpad-persistence/src/main/java/org/secretflow/secretpad/persistence/model/
└── FiJobStatusEnum.java                  # ✅ Enhanced status enum
```

---

## Benefits of New Architecture

### Before Refactoring

❌ **Issues**:
- 10+ places with deployment mode checks
- Special handling for `kuscia-system` scattered everywhere
- 7 states with transitions spread across 5 classes
- PSI阶段 via events, Serving阶段 via polling, inconsistent
- FiServingService: 1462 lines, multiple responsibilities
- String template-based PSI config (error-prone)
- Manual ConcurrentHashMap management
- Difficult to test, debug, extend

### After Refactoring

✅ **Benefits**:
- **Clear Separation**: Each component has one responsibility
- **Testable**: Easy to mock and unit test
- **Extensible**: Add new stages by implementing AbstractStageExecutor
- **Maintainable**: Deployment logic in one place (strategies)
- **Type-Safe**: Builder pattern replaces string templates
- **Consistent**: Uniform execution flow for all stages
- **Recoverable**: Built-in error handling and recovery
- **Observable**: Event-driven with clear state transitions

---

## Usage Guidelines

### Adding a New Execution Stage

1. Create executor class extending `AbstractStageExecutor`
2. Implement `doExecute()` with stage logic
3. Add stage to `ExecutionStage` enum in `FiJobStateMachine`
4. Update state transition rules in `FiJobStateMachine`
5. Register executor in `FiJobOrchestrator`
6. Update deployment strategies if needed

### Supporting a New Deployment Mode

1. Create new strategy class implementing `DeploymentStrategy`
2. Implement `shouldExecuteStage()` for each stage
3. Provide appropriate `SyncMechanism` for each stage
4. Update `DeploymentStrategyFactory` to return new strategy
5. Add tests for new deployment mode

### Handling a New Error Type

1. Update `DefaultErrorHandlingStrategy.classifyError()`
2. Add retry logic if retriable
3. Update `FiJobErrorHandler` for cleanup
4. Add logging and monitoring

---

## Testing Strategy

### Unit Tests

```java
// State machine tests
@Test
void testStateTransitions() {
    assertTrue(stateMachine.canTransition("RUNNING", "PSI_COMPLETED"));
    assertFalse(stateMachine.canTransition("SUCCEED", "FAILED"));
}

// Strategy tests
@Test
void testP2pStrategy() {
    DeploymentStrategy strategy = new P2pDeploymentStrategy(...);
    assertTrue(strategy.shouldExecuteStage(job, ExecutionStage.PSI));
}

// Executor tests
@Test
void testPsiStageExecutor() {
    StageResult result = psiExecutor.execute(context);
    assertTrue(result.isSuccess());
}
```

### Integration Tests

```java
// Full P2P flow test
@Test
void testP2pFullFlow() {
    String jobId = createTestJob();
    orchestrator.orchestrate(jobId);
    // Assert final status is SUCCEED
}

// Error recovery test
@Test
void testJobRecovery() {
    // Simulate job stuck in PSI_COMPLETED
    // Trigger recovery
    // Assert job completes successfully
}
```

---

## Performance Considerations

### Memory Optimization
- Stream-based CSV processing (no full load)
- Batch processing with configurable size
- Lazy context loading

### Concurrency
- Thread-safe state transitions
- Idempotency protection for critical operations
- Proper cleanup of scheduled tasks

### Network
- Configurable timeouts
- Exponential backoff for retries
- Connection pooling for HTTP clients

---

## Monitoring & Observability

### Key Metrics to Track
- Job execution time by stage
- Success/failure rates
- Retry counts
- Resource cleanup success rate
- Deployment mode distribution

### Logging Strategy
- TRACE: Detailed execution flow
- DEBUG: Decision points, state changes
- INFO: Stage start/complete, major events
- WARN: Retriable errors, unexpected conditions
- ERROR: Failures, exceptions

### Health Checks
- Orchestrator status
- Executor availability
- Kuscia connectivity
- Serving health

---

## Conclusion

This refactoring establishes a solid foundation for FI job execution with:

1. ✅ **Clear Architecture**: Layered design with separation of concerns
2. ✅ **Extensibility**: Easy to add stages, modes, error handlers
3. ✅ **Maintainability**: Each component has single responsibility
4. ✅ **Testability**: Mockable interfaces, dependency injection
5. ✅ **Type Safety**: Builder pattern, strong typing

The core architecture (Phase 1) is complete and provides a blueprint for completing the remaining phases. The next priority is splitting FiServingService and completing the stage executors.

---

## References

### Key Files
- State Machine: `FiJobStateMachine.java`
- Orchestrator: `FiJobOrchestrator.java`
- Strategy Factory: `DeploymentStrategyFactory.java`
- PSI Executor: `PsiStageExecutor.java`
- PSI Builder: `PsiJobConfigBuilder.java`

### Design Patterns
- GoF Design Patterns (Template Method, Strategy, Factory, Builder)
- Enterprise Integration Patterns (Orchestration, Routing)

### Related Documentation
- Original refactoring plan: `fi.plan.md`
- Kuscia API documentation
- SecretFlow component specifications

---

**Document Version**: 1.0  
**Last Updated**: 2025-01-08  
**Status**: Foundation Complete - Ready for Phase 2 Implementation



