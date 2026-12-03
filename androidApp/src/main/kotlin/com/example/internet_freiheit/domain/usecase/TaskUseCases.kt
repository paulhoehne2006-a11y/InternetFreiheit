package com.example.internet_freiheit.domain.usecase

import com.example.internet_freiheit.domain.engine.TaskEvaluator
import com.example.internet_freiheit.domain.model.ChoreTask
import com.example.internet_freiheit.domain.model.PinVerificationResult
import com.example.internet_freiheit.domain.model.TaskCompletion
import com.example.internet_freiheit.domain.model.TaskDayStatus
import com.example.internet_freiheit.domain.model.TaskEffect
import com.example.internet_freiheit.domain.repository.EnforcementController
import com.example.internet_freiheit.domain.repository.ParentAuthRepository
import com.example.internet_freiheit.domain.repository.TaskRepository
import com.example.internet_freiheit.domain.time.ClockSource
import com.example.internet_freiheit.domain.time.today
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import javax.inject.Inject

/** Today's tasks with their status; switches to the new day at midnight. */
class ObserveTodayTasksUseCase @Inject constructor(
    private val repository: TaskRepository,
    private val clock: ClockSource,
) {
    operator fun invoke(): Flow<List<TaskDayStatus>> = combine(
        repository.observeTasks(),
        repository.observeCompletions(),
        clock.currentDate(),
    ) { tasks, completions, date -> TaskEvaluator.dueOn(tasks, completions, date) }
}

/** One task in the parents' list. */
data class TaskListItem(
    val task: ChoreTask,
    val isDueToday: Boolean,
    val isDoneToday: Boolean,
)

data class TaskList(
    val today: LocalDate,
    /** Due today first, then the rest; each group by kind and title. */
    val items: List<TaskListItem>,
)

/** All tasks for the parents' overview, with today's status. */
class ObserveTaskListUseCase @Inject constructor(
    private val repository: TaskRepository,
    private val clock: ClockSource,
) {
    operator fun invoke(): Flow<TaskList> = combine(
        repository.observeTasks(),
        repository.observeCompletions(),
        clock.currentDate(),
    ) { tasks, completions, date ->
        val doneToday = completions.filter { it.date == date }.mapTo(HashSet()) { it.taskId }
        val items = tasks
            .map { TaskListItem(it, isDueToday = it.isDueOn(date), isDoneToday = it.id in doneToday) }
            .sortedWith(compareBy({ !it.isDueToday }, { it.task.kind.ordinal }, { it.task.title.lowercase() }))
        TaskList(date, items)
    }
}

/** Emits today's date and switches to the new one shortly after midnight. */
private fun ClockSource.currentDate(): Flow<LocalDate> = flow {
    while (true) {
        emit(today())
        val now = LocalDateTime.now(ZoneId.systemDefault())
        val untilMidnight = Duration.between(now, now.toLocalDate().plusDays(1).atStartOfDay()).toMillis()
        delay(untilMidnight + MIDNIGHT_SLACK_MILLIS)
    }
}.distinctUntilChanged()

private const val MIDNIGHT_SLACK_MILLIS = 1_000L

/** How today's tasks affect the access rules right now. */
class GetTaskEffectUseCase @Inject constructor(
    private val repository: TaskRepository,
    private val clock: ClockSource,
) {
    suspend operator fun invoke(): TaskEffect {
        val today = clock.today()
        return TaskEvaluator.effect(TaskEvaluator.dueOn(repository.getTasks(), repository.getCompletions(today), today))
    }
}

class SaveTaskUseCase @Inject constructor(
    private val repository: TaskRepository,
) {
    suspend operator fun invoke(task: ChoreTask) = repository.save(task)
}

class DeleteTaskUseCase @Inject constructor(
    private val repository: TaskRepository,
) {
    suspend operator fun invoke(taskId: Long) = repository.delete(taskId)
}

/** Confirmation by a parent inside the (already unlocked) parent area. */
class SetTaskDoneTodayUseCase @Inject constructor(
    private val repository: TaskRepository,
    private val clock: ClockSource,
) {
    suspend operator fun invoke(taskId: Long, done: Boolean) {
        val today = clock.today()
        if (done) {
            repository.confirm(TaskCompletion(taskId, today, clock.currentTimeMillis()))
        } else {
            repository.undoConfirmation(taskId, today)
        }
    }
}

/**
 * The child reports a task as done and a parent confirms it on the child's screen with the parent
 * PIN. Does not open the parent area.
 */
class ConfirmTaskWithPinUseCase @Inject constructor(
    private val auth: ParentAuthRepository,
    private val setTaskDoneToday: SetTaskDoneTodayUseCase,
    private val enforcement: EnforcementController,
) {
    suspend operator fun invoke(taskId: Long, pin: String): PinVerificationResult {
        val result = auth.verifyPin(pin)
        if (result == PinVerificationResult.Success) {
            setTaskDoneToday(taskId, done = true)
            enforcement.refresh()
        }
        return result
    }
}
