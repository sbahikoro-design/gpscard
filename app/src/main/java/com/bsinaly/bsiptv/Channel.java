package com.bsinaly.bsiptv;

public class Channel {
    public final String name;
    public final String url;
    public final String logo;
    public final String[] groups;
    public final String normId;
    /** Code pays africain (ci, sn, ml…) ou null. */
    public final String country;

    public Channel(String name, String url, String logo, String[] groups, String normId) {
        this(name, url, logo, groups, normId, null);
    }

    public Channel(String name, String url, String logo, String[] groups, String normId, String country) {
        this.name = name;
        this.url = url;
        this.logo = logo;
        this.groups = groups;
        this.normId = normId;
        this.country = country;
    }
}
