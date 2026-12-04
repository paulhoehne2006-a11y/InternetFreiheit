package com.example.internet_freiheit.domain.usecase

import com.example.internet_freiheit.domain.engine.TaskEvaluator
import com.example.internet_freiheit.domain.model.ChoreTask
import com.example.internet_freiheit.domain.model.PinVerificationResult
import com.example.internet_freiheit.domain.model.RewardPolicy
import com.example.internet_freiheit.domain.model.TaskCompletion
import com.example.internet_freiheit.domain.model.TaskDayStatus
import com.example.internet_freiheit.domain.model.TaskDoneRequest
import com.example.internet_freiheit.domain.model.TaskEffect
import com.example.internet_freiheit.domain.model.TaskKind
import com.example.internet_freiheit.domain.model.TaskSchedule
import com.example.internet_freiheit.domain.model.TaskStreak
import com.example.internet_freiheit.domain.repository.EnforcementController
import com.example.internet_freiheit.domain.repository.ParentAuthRepository
import com.example.internet_freiheit.domain.repository.RewardRepository
import com.example.internet_freiheit.domain.repository.TaskRepository
import com.example.internet_freiheit.domain.repository.TransactionRunner
import com.example.internet_freiheit.domain.time.ClockSource
import com.example.internet_freiheit.domain.time.evaluationTime
import com.example.internet_freiheit.domain.time.today
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import java.time.Duration
import java.time.Instant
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
        repository.observeDoneRequests(),
        clock.currentDate(),
    ) { tasks, completions, requests, date -> TaskEvaluator.dueOn(tasks, completions, date, requests) }
}

/** One task in the parents' list. */
data class TaskListItem(
    val task: ChoreTask,
    val isDueToday: Boolean,
    val isDoneToday: Boolean,
    /** The child reported it as done today; waiting for confirmation. */
    val isRequestedToday: Boolean = false,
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
        repository.observeDoneRequests(),
        clock.currentDate(),
    ) { tasks, completions, requests, date ->
        val doneToday = completions.filter { it.date == date }.mapTo(HashSet()) { it.taskId }
        val requestedToday = requests.filter { it.date == date }.mapTo(HashSet()) { it.taskId }
        val items = tasks
            // One-off tasks of past days are only kept as history for the streak.
            .filterNot { (it.schedule as? TaskSchedule.Once)?.date?.isBefore(date) == true }
            .map {
                TaskListItem(
                    task = it,
                    isDueToday = it.isDueOn(date),
                    isDoneToday = it.id in doneToday,
                    isRequestedToday = it.id !in doneToday && it.id in requestedToday,
                )
            }
            .sortedWith(compareBy({ !it.isDueToday }, { it.task.kind.ordinal }, { it.task.title.lowercase() }))
        TaskList(date, items)
    }
}

/** Emits today's date and switches to the new one shortly after midnight. */
private fun ClockSource.currentDate(): Flow<LocalDate> = flow {
    while (true) {
        emit(today())
        // Zoned maths: a day with a DST change is not 24 hours long.
        val now = Instant.ofEpochMilli(currentTimeMillis()).atZone(ZoneId.systemDefault())
        val untilMidnight = Duration.between(now, now.toLocalDate().plusDays(1).atStartOfDay(now.zone)).toMillis()
        delay(untilMidnight + MIDNIGHT_SLACK_MILLIS)
    }
}.distinctUntilChanged()

private const val MIDNIGHT_SLACK_MILLIS = 1_000L

/** How today's tasks affect the access rules right now. */
class GetTaskEffectUseCase @Inject constructor(
    private val repository: TaskRepository,
    private val rewards: RewardRepository,
    private val clock: ClockSource,
) {
    suspend operator fun invoke(): TaskEffect = at(clock.evaluationTime().dateTime)

    /**
     * The effect at [now] (today or a moment shortly ahead, e.g. after midnight): open required
     * tasks of that day and minute plus its redeemed and streak bonus. Confirmations are read from
     * the same [RewardPolicy.HISTORY_DAYS] window the streak counts over.
     */
    suspend fun at(now: LocalDateTime): TaskEffect {
        val today = now.toLocalDate()
        val tasks = repository.getTasks()
        val history = repository.getCompletionsSince(today.minusDays(RewardPolicy.HISTORY_DAYS))
        val streak = TaskEvaluator.streak(tasks, history, today, createdOn = ::createdOn)
        val statuses = TaskEvaluator.dueOn(tasks, history, today)
        val minuteOfDay = now.hour * MINUTES_PER_HOUR + now.minute
        val nextChange = TaskEvaluator.nextWindowChangeMinute(statuses, minuteOfDay)?.let { minute ->
            val millisOfDay = now.toLocalTime().toNanoOfDay() / NANOS_PER_MILLI
            minute * MILLIS_PER_MINUTE - millisOfDay
        }
        return TaskEvaluator.effect(
            statuses,
            extraBonusMinutes = rewards.redeemedOn(today) + streak.bonusMinutesToday,
            minuteOfDay = minuteOfDay,
        ).copy(changesInMillis = nextChange)
    }
}

/** Today's streak of days with all required tasks confirmed. */
class ObserveTaskStreakUseCase @Inject constructor(
    private val repository: TaskRepository,
    private val clock: ClockSource,
) {
    operator fun invoke(): Flow<TaskStreak> = combine(
        repository.observeTasks(),
        repository.observeCompletions(),
        clock.currentDate(),
    ) { tasks, completions, date -> TaskEvaluator.streak(tasks, completions, date, createdOn = ::createdOn) }
        .distinctUntilChanged()
}

private const val MINUTES_PER_HOUR = 60
private const val MILLIS_PER_MINUTE = 60_000L
private const val NANOS_PER_MILLI = 1_000_000L

private fun createdOn(task: ChoreTask): LocalDate =
    Instant.ofEpochMilli(task.createdAtMillis).atZone(ZoneId.systemDefault()).toLocalDate()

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
    private val rewards: RewardRepository,
    private val transaction: TransactionRunner,
    private val clock: ClockSource,
    private val enforcement: EnforcementController,
) {
    /**
     * A confirmed bonus task books its minutes on the reward account; undoing takes back what is
     * left of them. Task lookup and all writes happen in one transaction; the reward repository joins
     * it (Room transactions are re-entrant), so there is a single lock order.
     */
    suspend operator fun invoke(taskId: Long, done: Boolean) {
        val today = clock.today()
        val now = clock.currentTimeMillis()
        transaction.run {
            val task = repository.getTasks().firstOrNull { it.id == taskId } ?: return@run
            // Only tasks due today can be confirmed; undoing is always possible.
            if (done && !task.isDueOn(today)) return@run
            if (done) {
                repository.confirm(TaskCompletion(taskId, today, now))
                repository.withdrawDoneRequest(taskId, today)
                if (task.kind == TaskKind.BONUS) rewards.earn(taskId, today, task.bonusMinutes, now)
            } else {
                repository.undoConfirmation(taskId, today)
                rewards.revokeEarned(taskId, today, now)
            }
        }
        enforcement.refresh()
    }
}

/** The child reports a due task as done; it stays open until a parent confirms it. */
class RequestTaskDoneUseCase @Inject constructor(
    private val repository: TaskRepository,
    private val clock: ClockSource,
) {
    suspend operator fun invoke(taskId: Long) {
        val today = clock.today()
        val task = repository.getTasks().firstOrNull { it.id == taskId } ?: return
        if (!task.isDueOn(today) || repository.getCompletions(today).any { it.taskId == taskId }) return
        repository.requestDone(TaskDoneRequest(taskId, today, clock.currentTimeMillis()))
    }
}

/** The child takes back a done report. */
class WithdrawTaskDoneRequestUseCase @Inject constructor(
    private val repository: TaskRepository,
    private val clock: ClockSource,
) {
    suspend operator fun invoke(taskId: Long) = repository.withdrawDoneRequest(taskId, clock.today())
}

class ObserveRewardBalanceUseCase @Inject constructor(
    private val rewards: RewardRepository,
) {
    operator fun invoke(): Flow<Int> = rewards.observeBalance()
}

/** The child redeems earned minutes: every daily limit is raised by them for today. */
class RedeemRewardUseCase @Inject constructor(
    private val rewards: RewardRepository,
    private val clock: ClockSource,
    private val enforcement: EnforcementController,
) {
    suspend operator fun invoke(minutes: Int): Boolean {
        require(minutes in RewardPolicy.REDEEM_OPTIONS_MINUTES) { "Unsupported amount: $minutes" }
        val redeemed = rewards.redeem(minutes, clock.today(), clock.currentTimeMillis())
        if (redeemed) enforcement.refresh()
        return redeemed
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
