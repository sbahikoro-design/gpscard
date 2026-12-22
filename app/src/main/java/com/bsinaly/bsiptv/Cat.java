package com.bsinaly.bsiptv;

import java.util.ArrayList;
import java.util.List;

/** Une catégorie, avec ses éventuelles sous-catégories (pays, genres). */
public final class Cat {
    public final String id;
    public final String title;
    public List<Channel> list;
    public final ArrayList<Cat> subs = new ArrayList<>();

    public Cat(String id, String title, List<Channel> list) {
        this.id = id;
        this.title = title;
        this.list = list;
    }
}
