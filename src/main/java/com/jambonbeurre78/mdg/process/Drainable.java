package com.jambonbeurre78.mdg.process;

/** A motor whose energy buffer /mdg stop empties (its supply cut: it runs down). */
public interface Drainable {
    void drain();
}
