package com.example.ui.screens.gallery

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.data.cloud.CloudCreationMeta
import com.example.data.cloud.QusaiCloudRepository
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File

enum class GalleryFilter { ALL, IMAGE, VIDEO }

class GalleryViewModel(
    private val appContext: Context,
    private val userId: String,
    private val cloudRepo: QusaiCloudRepository
) : ViewModel() {

    private val _filter = MutableStateFlow(GalleryFilter.ALL)
    val filter: StateFlow<GalleryFilter> = _filter.asStateFlow()

    val allCreations: StateFlow<List<CloudCreationMeta>> = cloudRepo.observeCreations(userId)
        .catch { error ->
            val fsErr = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (fsErr == null && error is CancellationException) throw error
            emit(emptyList())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val creations: StateFlow<List<CloudCreationMeta>> = combine(allCreations, _filter) { items, active ->
        when (active) {
            GalleryFilter.ALL -> items
            GalleryFilter.IMAGE -> items.filter { it.mediaType == "IMAGE" }
            GalleryFilter.VIDEO -> items.filter { it.mediaType == "VIDEO" }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val recentCreations: StateFlow<List<CloudCreationMeta>> = combine(allCreations, _filter) { items, _ ->
        items.take(8)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun setFilter(filter: GalleryFilter) {
        _filter.value = filter
    }

    fun deleteCreation(item: CloudCreationMeta) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { File(item.localFilePath).delete() }
            item.localThumbnailPath?.let { thumb ->
                if (thumb != item.localFilePath) {
                    runCatching { File(thumb).delete() }
                }
            }
            cloudRepo.deleteCreationMeta(item.id)
        }
    }

    companion object {
        fun provideFactory(
            context: Context,
            userId: String,
            cloudRepo: QusaiCloudRepository
        ): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                GalleryViewModel(context.applicationContext, userId, cloudRepo)
            }
        }
    }
}
