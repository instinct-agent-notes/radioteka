package com.radioteka.app;

public class Station {
    public String id;
    public String name;
    public String category;
    public String url;
    public String logo;
    /**
     * Optional endpoint that hands back the real stream URL at play time, for
     * stations whose own site only publishes short lived, signed URLs.
     */
    public String resolve;
}
