package com.drbadr.clinic;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;

import java.util.List;
import java.util.Map;

/** أدابتر عام بيملا صف من بيانات المستند */
public class MapAdapter extends BaseAdapter {

    public interface Binder { void bind(View row, Map<String, Object> item); }

    private final Context ctx;
    private final int layout;
    private final List<Map<String, Object>> items;
    private final Binder binder;

    public MapAdapter(Context c, int layout, List<Map<String, Object>> items, Binder b) {
        this.ctx = c;
        this.layout = layout;
        this.items = items;
        this.binder = b;
    }

    @Override public int getCount() { return items.size(); }
    @Override public Object getItem(int i) { return items.get(i); }
    @Override public long getItemId(int i) { return i; }

    @Override
    public View getView(int pos, View convert, ViewGroup parent) {
        View row = convert;
        if (row == null) row = LayoutInflater.from(ctx).inflate(layout, parent, false);
        binder.bind(row, items.get(pos));
        return row;
    }
}
