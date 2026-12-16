package ru.bookreceipts.app.cooking

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class CookingStopRequest(
    val runId: Long,
    val run: CookingRun
)

class CookingRuntime {
    private val _active = MutableStateFlow<CookingRun?>(null)
    val active: StateFlow<CookingRun?> = _active.asStateFlow()

    private val _stopRequests = MutableStateFlow<CookingStopRequest?>(null)
    val stopRequests: StateFlow<CookingStopRequest?> = _stopRequests.asStateFlow()

    @Volatile
    var attachedRecipeId: Long? = null
        private set

    val isAttached: Boolean get() = attachedRecipeId != null

    fun attach(recipeId: Long) {
        attachedRecipeId = recipeId
    }

    fun detach(recipeId: Long) {
        if (attachedRecipeId == recipeId) attachedRecipeId = null
    }

    fun current(): CookingRun? = _active.value

    fun setActive(run: CookingRun?) {
        _active.value = run
    }

    fun clearActive(runId: Long? = null) {
        if (runId == null) {
            _active.value = null
        } else if (_active.value?.id == runId) {
            _active.value = null
        }
    }

    fun clearForRecipe(recipeId: Long) {
        if (_active.value?.recipeId == recipeId) _active.value = null
    }

    fun postStop(request: CookingStopRequest) {
        _stopRequests.value = request
    }

    fun consumeStop(runId: Long) {
        if (_stopRequests.value?.runId == runId) _stopRequests.value = null
    }
}
