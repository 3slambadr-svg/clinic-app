package com.drbadr.clinic;

import android.view.View;

/**
 * عقد التابات: كل شاشة رئيسية بتبني الواجهة مرة واحدة وبتتحدث لما البيانات تتغير.
 * الشل (MainActivity) مسؤول عن التنقل والاختيار، والتاب مسؤول عن محتواه بس.
 */
public abstract class Tab {

    protected final MainActivity host;

    public Tab(MainActivity host) {
        this.host = host;
    }

    /** يبني الواجهة مرة واحدة ويرجّع الجذر */
    public abstract View build();

    /** يتنادى كل ما البيانات تتغير أو التاب يتفتح */
    public abstract void update();
}
