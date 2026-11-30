package fr.arthurbrugiere.forgeline.actions

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import fr.arthurbrugiere.forgeline.core.data.actions.ActionsRepository
import fr.arthurbrugiere.forgeline.core.forge.ForgeError
import fr.arthurbrugiere.forgeline.core.forge.ForgeResult
import fr.arthurbrugiere.forgeline.core.model.DispatchInput
import fr.arthurbrugiere.forgeline.core.model.DispatchInputType
import fr.arthurbrugiere.forgeline.core.model.RepoId
import fr.arthurbrugiere.forgeline.core.model.Workflow
import fr.arthurbrugiere.forgeline.repo.Loadable
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

data class DispatchUiState(
    val workflows: Loadable<List<Workflow>> = Loadable.Idle,
    val triggers: Map<Long, Loadable<List<DispatchInput>?>> = emptyMap(),
    val selected: Workflow? = null,
    val ref: String = "",
    val inputs: Loadable<List<DispatchInput>?> = Loadable.Idle,
    val values: Map<String, String> = emptyMap(),
    val sending: Boolean = false,
    val sendError: ForgeError? = null,
    val started: Boolean = false,
) {
    val sortedWorkflows: List<Workflow>
        get() = (workflows as? Loadable.Loaded)?.value.orEmpty().sortedBy { workflow ->
            when (val trigger = triggers[workflow.id]) {
                is Loadable.Loaded -> if (trigger.value != null) 0 else 2
                else -> 1
            }
        }

    fun canStartByHand(workflow: Workflow): Boolean? = when (val trigger = triggers[workflow.id]) {
        is Loadable.Loaded -> trigger.value != null
        is Loadable.Failed -> true
        else -> null
    }

    val missing: List<String>
        get() = ((inputs as? Loadable.Loaded)?.value.orEmpty())
            .filter { it.required && values[it.name].isNullOrBlank() }
            .map { it.name }

    val canStart: Boolean
        get() = selected != null && ref.isNotBlank() && (inputs as? Loadable.Loaded)?.value != null && missing.isEmpty() && !sending
}

@HiltViewModel(assistedFactory = DispatchViewModel.Factory::class)
class DispatchViewModel @AssistedInject constructor(
    @Assisted private val repo: RepoId,
    @Assisted private val defaultBranch: String,
    private val actions: ActionsRepository,
) : ViewModel() {
    @AssistedFactory
    interface Factory {
        fun create(repo: RepoId, defaultBranch: String): DispatchViewModel
    }

    private val _state = MutableStateFlow(DispatchUiState(ref = defaultBranch))
    val state: StateFlow<DispatchUiState> = _state.asStateFlow()

    fun open() {
        _state.update { DispatchUiState(workflows = it.workflows, triggers = it.triggers, ref = defaultBranch) }
        if (_state.value.workflows is Loadable.Loaded) return
        _state.update { it.copy(workflows = Loadable.Loading) }
        viewModelScope.launch {
            val result = actions.workflows(repo)
            _state.update { it.copy(workflows = result.toLoadable()) }
            if (result is ForgeResult.Success) readTriggers(result.value)
        }
    }

    private suspend fun readTriggers(workflows: List<Workflow>) = coroutineScope {
        val gate = Semaphore(TRIGGER_READS)
        workflows.forEach { workflow ->
            launch {
                gate.withPermit {
                    val result = actions.dispatchInputs(repo, workflow, defaultBranch)
                    _state.update { it.copy(triggers = it.triggers + (workflow.id to result.toLoadable())) }
                }
            }
        }
    }

    fun select(workflow: Workflow?) {
        _state.update { it.copy(selected = workflow, inputs = Loadable.Idle, values = emptyMap(), sendError = null) }
        if (workflow == null) return
        val known = _state.value.triggers[workflow.id] as? Loadable.Loaded
        if (known != null && _state.value.ref == defaultBranch) showInputs(workflow, known) else loadInputs()
    }

    fun setRef(ref: String) = _state.update { it.copy(ref = ref) }

    fun loadInputs() {
        val workflow = _state.value.selected ?: return
        val ref = _state.value.ref.trim().ifEmpty { defaultBranch }
        _state.update { it.copy(inputs = Loadable.Loading) }
        viewModelScope.launch {
            showInputs(workflow, actions.dispatchInputs(repo, workflow, ref).toLoadable())
        }
    }

    private fun showInputs(workflow: Workflow, inputs: Loadable<List<DispatchInput>?>) = _state.update { state ->
        if (state.selected != workflow) return@update state
        val defaults = (inputs as? Loadable.Loaded)?.value.orEmpty()
            .mapNotNull { input -> (input.default ?: if (input.type == DispatchInputType.BOOLEAN) "false" else null)?.let { input.name to it } }
            .toMap()
        state.copy(inputs = inputs, values = defaults + state.values)
    }

    fun setValue(name: String, value: String) = _state.update { it.copy(values = it.values + (name to value)) }

    fun start() {
        val state = _state.value
        val workflow = state.selected ?: return
        if (!state.canStart) return
        _state.update { it.copy(sending = true, sendError = null) }
        viewModelScope.launch {
            val declared = (state.inputs as? Loadable.Loaded)?.value.orEmpty().map { it.name }.toSet()
            val inputs = state.values.filterKeys { it in declared }.filterValues { it.isNotEmpty() }
            val result = actions.dispatch(repo, workflow, state.ref.trim(), inputs)
            _state.update {
                it.copy(sending = false, sendError = (result as? ForgeResult.Failure)?.error, started = result is ForgeResult.Success)
            }
        }
    }

    companion object {
        const val TRIGGER_READS = 4
    }

    private fun <T> ForgeResult<T>.toLoadable(): Loadable<T> = when (this) {
        is ForgeResult.Success -> Loadable.Loaded(value)
        is ForgeResult.Failure -> Loadable.Failed(error)
    }
}
