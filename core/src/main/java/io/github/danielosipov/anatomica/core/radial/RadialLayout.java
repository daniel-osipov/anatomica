package io.github.danielosipov.anatomica.core.radial;

import java.util.ArrayList;
import java.util.List;

/** Pages and sectors of the radial ability menu (Spec 8.3). */
public final class RadialLayout {
    /** No sector: the pointer is in the dead zone or the page is empty. */
    public static final int NONE = -1;

    private RadialLayout() {}

    /**
     * Splits {@code groups} into pages of at most {@code perPage} entries. A group that does not fit on the rest of a
     * page starts a new one; only a group larger than a page is split.
     */
    public static <T> List<List<T>> pages(List<List<T>> groups, int perPage) {
        List<List<T>> pages = new ArrayList<>();
        List<T> page = new ArrayList<>();
        for (List<T> group : groups) {
            if (!page.isEmpty() && page.size() + group.size() > perPage) {
                pages.add(page);
                page = new ArrayList<>();
            }
            for (T entry : group) {
                if (page.size() == perPage) {
                    pages.add(page);
                    page = new ArrayList<>();
                }
                page.add(entry);
            }
        }
        if (!page.isEmpty()) {
            pages.add(page);
        }
        return pages;
    }

    /** The page {@code delta} pages from {@code page}, wrapping around; 0 without pages. */
    public static int turn(int page, int pages, int delta) {
        return pages == 0 ? 0 : Math.floorMod(page + delta, pages);
    }

    /** Direction of the middle of sector {@code index}, in radians with y down: the first is on top, then clockwise. */
    public static double angle(int index, int count) {
        return index * 2.0 * Math.PI / count - Math.PI / 2.0;
    }

    /** The sector a pointer at ({@code dx}, {@code dy}) from the centre is in, or {@link #NONE}. */
    public static int sector(double dx, double dy, int count, double deadZone) {
        if (count == 0 || Math.hypot(dx, dy) < deadZone) {
            return NONE;
        }
        double turns = (Math.atan2(dy, dx) + Math.PI / 2.0) / (2.0 * Math.PI);
        return Math.floorMod((int) Math.round(turns * count), count);
    }
}
