package moe.shizuku.manager.management

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import androidx.activity.ComponentActivity
import androidx.annotation.MainThread
import androidx.fragment.app.Fragment
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import moe.shizuku.manager.authorization.AuthorizationManager
import moe.shizuku.manager.utils.UserHandleCompat
import rikka.lifecycle.Resource
import rikka.lifecycle.activityViewModels
import rikka.lifecycle.viewModels

@MainThread
fun ComponentActivity.appsViewModel() = viewModels { AppsViewModel(this) }

@MainThread
fun Fragment.appsViewModel() = activityViewModels { AppsViewModel(requireContext()) }

class AppsViewModel(context: Context) : ViewModel() {

    private val context = context.applicationContext

    private val _packages = MutableLiveData<Resource<List<AppItem>>>()
    val packages = _packages as LiveData<Resource<List<AppItem>>>

    private val _grantedCount = MutableLiveData<Resource<Int>>()
    val grantedCount = _grantedCount as LiveData<Resource<Int>>

    fun load(onlyCount: Boolean = false) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val packages = AuthorizationManager.getPackages()
                val list = if (onlyCount) null else ArrayList<AppItem>(packages.size)
                val myUserId = UserHandleCompat.myUserId()
                var count = 0
                for (pi in packages) {
                    val ai = pi.applicationInfo ?: continue
                    if (AuthorizationManager.granted(pi.packageName, ai.uid)) count++
                }

                if (list != null) {
                    for (chunk in packages.chunked(LABEL_LOAD_PARALLELISM)) {
                        coroutineScope {
                            list.addAll(
                                chunk.map { pi ->
                                    async { createAppItem(pi, myUserId) }
                                }.awaitAll().filterNotNull()
                            )
                        }
                    }
                }
                if (list != null) _packages.postValue(Resource.success(list))
                _grantedCount.postValue(Resource.success(count))
            } catch (e: CancellationException) {

            } catch (e: Throwable) {
                _packages.postValue(Resource.error(e, null))
                _grantedCount.postValue(Resource.error(e, 0))
            }
        }
    }

    private fun createAppItem(packageInfo: PackageInfo, myUserId: Int): AppItem? {
        val ai = packageInfo.applicationInfo ?: return null
        return AppItem(
            packageInfo = packageInfo,
            label = AppLabelCache.get(context, packageInfo, myUserId),
            packageName = packageInfo.packageName,
            uid = ai.uid,
            hasShizukuApi = AuthorizationManager.isShizukuClient(packageInfo),
            isSystem = (ai.flags and ApplicationInfo.FLAG_SYSTEM) != 0
        )
    }

    private companion object {
        const val LABEL_LOAD_PARALLELISM = 16
    }
}
