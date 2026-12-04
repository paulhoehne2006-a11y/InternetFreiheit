package com.example.internet_freiheit.ui.parent.tasks

import kotlinx.coroutines.CancellationException
import com.example.internet_freiheit.ui.common.UiMessageQueue
import com.example.internet_freiheit.R
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.internet_freiheit.domain.model.ChoreTask
import com.example.internet_freiheit.domain.model.TaskKind
import com.example.internet_freiheit.domain.model.TaskSchedule
import com.example.internet_freiheit.domain.model.TimeWindow
import com.example.internet_freiheit.domain.repository.EnforcementController
import com.example.internet_freiheit.domain.repository.TaskRepository
import com.example.internet_freiheit.domain.time.ClockSource
import com.example.internet_freiheit.domain.usecase.DeleteTaskUseCase
import com.example.internet_freiheit.domain.usecase.ObserveTaskListUseCase
import com.example.internet_freiheit.domain.usecase.SaveTaskUseCase
import com.example.internet_freiheit.domain.usecase.SetTaskDoneTodayUseCase
import com.example.internet_freiheit.domain.usecase.TaskListItem
import com.example.internet_freiheit.ui.common.WhileUiSubscribed
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.DayOfWeek
import java.time.LocalDate
import javax.inject.Inject

data class TasksUiState(
    val isLoading: Boolean = true,
    val today: LocalDate = LocalDate.MIN,
    val items: List<TaskListItem> = emptyList(),
    val loadFailed: Boolean = false,
)

/** Input of the add/edit dialog; validated before saving. */
data class TaskDraft(
    val id: Long = ChoreTask.NEW_ID,
    val title: String = "",
    val kind: TaskKind = TaskKind.REQUIRED,
    val bonusMinutes: Int = DEFAULT_BONUS_MINUTES,
    val isWeekly: Boolean = false,
    val date: LocalDate,
    val days: Set<DayOfWeek> = emptySet(),
    val createdAtMillis: Long = 0L,
    val window: TimeWindow? = null,
) {
    val isValid: Boolean
        get() = title.isNotBlank() && (!isWeekly || days.isNotEmpty())

    companion object {
        const val DEFAULT_BONUS_MINUTES = 15

        fun from(task: ChoreTask, today: LocalDate): TaskDraft = TaskDraft(
            id = task.id,
            title = task.title,
            kind = task.kind,
            bonusMinutes = task.bonusMinutes.takeIf { it > 0 } ?: DEFAULT_BONUS_MINUTES,
            isWeekly = task.schedule is TaskSchedule.Weekly,
            date = (task.schedule as? TaskSchedule.Once)?.date ?: today,
            days = (task.schedule as? TaskSchedule.Weekly)?.days.orEmpty(),
            createdAtMillis = task.createdAtMillis,
            window = task.window,
        )
    }
}

@HiltViewModel
class TasksViewModel @Inject constructor(
    observeTaskList: ObserveTaskListUseCase,
    private val taskRepository: TaskRepository,
    private val saveTask: SaveTaskUseCase,
    private val deleteTask: DeleteTaskUseCase,
    private val setTaskDoneToday: SetTaskDoneTodayUseCase,
    private val enforcement: EnforcementController,
    private val clock: ClockSource,
) : ViewModel() {

    private val writeMutex = Mutex()

    private val reloadRequests = MutableStateFlow(0)

    @OptIn(ExperimentalCoroutinesApi::class)
    val uiState: StateFlow<TasksUiState> = reloadRequests
        .flatMapLatest {
            observeTaskList()
                .map { TasksUiState(isLoading = false, today = it.today, items = it.items) }
                .onStart { emit(TasksUiState()) }
                .catch { e ->
                    Log.w(TAG, "Loading tasks failed", e)
                    emit(TasksUiState(isLoading = false, loadFailed = true))
                }
        }
        .stateIn(viewModelScope, WhileUiSubscribed, TasksUiState())

    fun retry() {
        reloadRequests.value++
    }

    fun save(draft: TaskDraft) {
        if (!draft.isValid) return
        val task = ChoreTask(
            id = draft.id,
            title = draft.title.trim(),
            kind = draft.kind,
            bonusMinutes = if (draft.kind == TaskKind.BONUS) draft.bonusMinutes.coerceIn(0, ChoreTask.MAX_BONUS_MINUTES) else 0,
            schedule = if (draft.isWeekly) TaskSchedule.Weekly(draft.days) else TaskSchedule.Once(draft.date),
            createdAtMillis = if (draft.id == ChoreTask.NEW_ID) clock.currentTimeMillis() else draft.createdAtMillis,
            window = draft.window?.takeUnless { it.crossesMidnight },
        )
        changeAndEnforce {
            saveTask(task)
            messages.show(R.string.task_saved_message)
        }
    }

    fun delete(taskId: Long) = changeAndEnforce {
        deleteTask(taskId)
        messages.show(R.string.task_deleted_message)
    }

    fun setDoneToday(taskId: Long, done: Boolean) = changeAndEnforce {
        setTaskDoneToday(taskId, done)
        if (done) {
            messages.show(R.string.task_confirmed_message, actionRes = R.string.action_undo, onAction = { undoDone(taskId) })
        } else {
            messages.show(R.string.task_unconfirmed_message)
        }
    }

    private fun undoDone(taskId: Long) = changeAndEnforce {
        if (taskRepository.getTasks().none { it.id == taskId }) return@changeAndEnforce
        setTaskDoneToday(taskId, false)
    }

    /** Task changes can lock or unlock apps right away. */
    private fun changeAndEnforce(change: suspend () -> Unit) {
        viewModelScope.launch {
            writeMutex.withLock {
                try {
                    change()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "Changing tasks failed", e)
                    messages.show(R.string.action_failed_message)
                }
                enforcement.refresh()
            }
        }
    }

    val messages = UiMessageQueue()

    private companion object {
        const val TAG = "Tasks"
    }
}
