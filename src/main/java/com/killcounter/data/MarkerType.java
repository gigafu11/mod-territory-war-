package com.killcounter.data;

/** Типы меток союзников. На проводе передаётся ordinal(). */
public enum MarkerType {
    BASE,           // главная база стоит
    POINT,          // захваченная точка / фронтовой чанк
    CONTESTED,      // точка в процессе захвата
    BASE_LOST,      // потерянная база
    BASE_ATTACKED,  // база атакована (мигает)
    COMBAT;         // место боя

    private static final MarkerType[] V = values();

    public static MarkerType byId(int id) {
        return id >= 0 && id < V.length ? V[id] : null;
    }
}
