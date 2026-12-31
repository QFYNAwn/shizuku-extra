package moe.shizuku.manager.management;

import java.util.List;

import rikka.recyclerview.BaseRecyclerViewAdapter;
import rikka.recyclerview.ClassCreatorPool;

public class AppsAdapter extends BaseRecyclerViewAdapter<ClassCreatorPool> {

    public AppsAdapter() {
        super();

        getCreatorPool().putRule(AppItem.class, AppViewHolder.CREATOR);
        getCreatorPool().putRule(AppListHeader.class, AppListHeaderViewHolder.CREATOR);
        getCreatorPool().putRule(AppListLoading.class, AppListLoadingViewHolder.CREATOR);
        getCreatorPool().putRule(Object.class, EmptyViewHolder.CREATOR);
        setHasStableIds(true);
    }

    @Override
    public long getItemId(int position) {
        Object item = getItemAt(position);
        if (item instanceof AppListHeader) {
            return Long.MIN_VALUE;
        }
        if (item instanceof AppListLoading) {
            return Long.MIN_VALUE + 2L;
        }
        if (item instanceof AppItem) {
            AppItem app = (AppItem) item;
            return (app.getPackageName().hashCode() * 31L) ^ app.getUid();
        }
        return Long.MIN_VALUE + 1L;
    }

    @Override
    public ClassCreatorPool onCreateCreatorPool() {
        return new ClassCreatorPool();
    }

    public void updateData(AppListHeader header, List<AppItem> data) {
        getItems().clear();
        getItems().add(header);
        if (data.isEmpty()) {
            getItems().add(new Object());
        } else {
            getItems().addAll(data);
        }
        notifyDataSetChanged();
    }

    public void updateLoading() {
        getItems().clear();
        getItems().add(AppListLoading.INSTANCE);
        notifyDataSetChanged();
    }
}
