package moe.shizuku.manager.management

import android.os.Bundle
import android.util.TypedValue
import android.view.Menu
import android.widget.Toast
import androidx.appcompat.widget.SearchView
import androidx.recyclerview.widget.RecyclerView.AdapterDataObserver
import moe.shizuku.manager.R
import moe.shizuku.manager.app.AppBarActivity
import moe.shizuku.manager.authorization.AuthorizationManager
import moe.shizuku.manager.databinding.AppsActivityBinding
import rikka.lifecycle.Status
import rikka.recyclerview.addEdgeSpacing
import rikka.recyclerview.fixEdgeEffect
import rikka.shizuku.Shizuku
import java.util.*

class ApplicationManagementActivity : AppBarActivity() {

    private val viewModel by appsViewModel()
    private val adapter = AppsAdapter()
    private lateinit var binding: AppsActivityBinding
    private var allItems: List<AppItem> = emptyList()
    private var filter = AppFilter.ALL
    private var searchQuery = ""
    private var hasLoaded = false

    private val binderDeadListener = Shizuku.OnBinderDeadListener {
        if (!isFinishing) {
            finish()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (!Shizuku.pingBinder()) {
            finish()
            return
        }

        binding = AppsActivityBinding.inflate(layoutInflater)
        setContentView(binding.root)

        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        supportActionBar?.title = getString(R.string.home_app_management_title)
        updateModeSubtitle()

        viewModel.packages.observe(this) {
            when (it.status) {
                Status.SUCCESS -> {
                    allItems = it.data ?: emptyList()
                    hasLoaded = true
                    applyFilter(scrollToTop = true)
                }
                Status.ERROR -> {
                    finish()
                    val tr = it.error
                    Toast.makeText(this, Objects.toString(tr, "unknown"), Toast.LENGTH_SHORT).show()
                    tr.printStackTrace()
                }
                Status.LOADING -> {

                }
            }
        }

        val recyclerView = binding.list
        recyclerView.adapter = adapter
        recyclerView.fixEdgeEffect()
        recyclerView.addEdgeSpacing(top = 8f, bottom = 8f, unit = TypedValue.COMPLEX_UNIT_DIP)

        adapter.registerAdapterDataObserver(object : AdapterDataObserver() {
            override fun onItemRangeChanged(positionStart: Int, itemCount: Int, payload: Any?) {
                binding.list.post { applyFilter() }
            }
        })

        applyFilter(scrollToTop = true)
        if (viewModel.packages.value == null) {
            viewModel.load()
        }

        Shizuku.addBinderDeadListener(binderDeadListener)
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.app_management, menu)
        val searchItem = menu.findItem(R.id.action_search)
        val searchView = searchItem?.actionView as? SearchView
        searchView?.let { view ->
            view.queryHint = getString(R.string.app_management_search_hint)
            view.setOnQueryTextListener(object : SearchView.OnQueryTextListener {
                override fun onQueryTextSubmit(query: String?): Boolean {
                    searchQuery = query.orEmpty()
                    applyFilter(scrollToTop = true)
                    return true
                }

                override fun onQueryTextChange(newText: String?): Boolean {
                    searchQuery = newText.orEmpty()
                    applyFilter(scrollToTop = true)
                    return true
                }
            })
            view.setOnCloseListener {
                searchQuery = ""
                view.setQuery("", false)
                applyFilter(scrollToTop = true)
                updateModeSubtitle()
                false
            }
        }
        return true
    }

    override fun onDestroy() {
        super.onDestroy()

        Shizuku.removeBinderDeadListener(binderDeadListener)
    }

    override fun onResume() {
        super.onResume()
        updateModeSubtitle()
        if (this::binding.isInitialized) {
            applyFilter()
        }
    }

    private fun applyFilter(scrollToTop: Boolean = false) {
        if (isFinishing || isDestroyed) return
        if (!hasLoaded) {
            adapter.updateLoading()
            return
        }

        val authorized = HashMap<Int, Boolean>()
        fun isAuthorized(item: AppItem): Boolean = authorized.getOrPut(item.uid) {
            AuthorizationManager.granted(item.packageName, item.uid)
        }

        val query = searchQuery.trim()
        val visibleItems = allItems.asSequence()
            .filter { item ->
                val matchesQuery = query.isEmpty() ||
                    item.label.contains(query, ignoreCase = true) ||
                    item.packageName.contains(query, ignoreCase = true)
                val matchesFilter = when (filter) {
                    AppFilter.ALL -> true
                    AppFilter.AUTHORIZED -> isAuthorized(item)
                    AppFilter.UNAUTHORIZED -> !isAuthorized(item)
                }
                matchesQuery && matchesFilter
            }
            .sortedWith(
                compareByDescending<AppItem> { isAuthorized(it) }
                    .thenByDescending { it.hasShizukuApi }
                    .thenBy { it.isSystem }
                    .thenBy { it.packageName }
                    .thenBy { it.uid }
            )
            .toList()

        adapter.updateData(
            AppListHeader(filter) { newFilter ->
                if (filter != newFilter) {
                    filter = newFilter
                    applyFilter(scrollToTop = true)
                }
            },
            visibleItems
        )
        if (scrollToTop) {
            binding.list.scrollToPosition(0)
        }
    }

    private fun updateModeSubtitle() {
        val uid = try {
            Shizuku.getUid()
        } catch (_: Throwable) {
            return
        }
        val mode = getString(
            if (uid == 0) R.string.app_management_mode_root
            else R.string.app_management_mode_adb
        )
        supportActionBar?.subtitle = getString(R.string.app_management_current_start_mode, mode)
    }
}
