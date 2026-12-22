package com.drbadr.clinic;

import android.view.View;

/** تاب مستلزمات العيادة — بيلف نفس شاشة المستلزمات اللي كانت جوه المتابعة. */
public class SuppliesTab extends Tab {

    private final MainActivity host;
    SuppliesView view;
    View root;

    public SuppliesTab(MainActivity h) {
        super(h);
        host = h;
    }

    @Override public View build() {
        if (root != null) return root;
        view = new SuppliesView(host);
        root = view.build();
        return root;
    }

    @Override public void update() {
        if (view != null) view.update();
    }
}
