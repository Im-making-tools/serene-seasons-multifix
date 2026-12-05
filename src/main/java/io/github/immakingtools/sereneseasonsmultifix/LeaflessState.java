package io.github.immakingtools.sereneseasonsmultifix;

import sereneseasons.api.season.Season;
import java.util.List;

/** Server leaf-passability and lighting flag; the client tracks visual visibility separately. */
public final class LeaflessState {

    public static volatile boolean leafless;

    public static boolean matches(Season.SubSeason sub, List<? extends String> names) {
        String name = sub.getSerializedName();
        for (String s : names) {
            if (s.equalsIgnoreCase(name)) return true;
        }
        return false;
    }

    /** Sets the flag; returns true on a flip. */
    public static boolean update(boolean now) {
        if (now == leafless) return false;
        leafless = now;
        return true;
    }

    private LeaflessState() {}
}
