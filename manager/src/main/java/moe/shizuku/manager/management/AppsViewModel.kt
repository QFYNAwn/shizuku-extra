package moe.shizuku.manager.management

import android.content.Context
import android.content.pm.ApplicationInfo
import androidx.activity.ComponentActivity
import androidx.annotation.MainThread
import androidx.fragment.app.Fragment
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import moe.shizuku.manager.authorization.AuthorizationManager
import moe.shizuku.manager.utils.ShizukuSystemApis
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
                AuthorizationManager.invalidateGrantedCache()
                val packages = AuthorizationManager.getPackages()
                val list = if (onlyCount) null else ArrayList<AppItem>(packages.size)
                val pm = context.packageManager
                val myUserId = UserHandleCompat.myUserId()
                var count = 0
                for (pi in packages) {
                    val ai = pi.applicationInfo ?: continue
                    if (AuthorizationManager.granted(pi.packageName, ai.uid)) count++

                    if (list != null) {
                        val userId = UserHandleCompat.getUserId(ai.uid)
                        val baseLabel = try {
                            ai.loadLabel(pm).toString()
                        } catch (_: Throwable) {
                            pi.packageName
                        }
                        val label = if (userId != myUserId) {
                            val userName = try {
                                ShizukuSystemApis.getUserInfo(userId).name
                            } catch (_: Throwable) {
                                userId.toString()
                            }
                            "$baseLabel - $userName ($userId)"
                        } else {
                            baseLabel
                        }
                        list.add(
                            AppItem(
                                packageInfo = pi,
                                label = label,
                                packageName = pi.packageName,
                                uid = ai.uid,
                                hasShizukuApi = AuthorizationManager.isShizukuClient(pi),
                                isSystem = (ai.flags and ApplicationInfo.FLAG_SYSTEM) != 0
                            )
                        )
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
}
