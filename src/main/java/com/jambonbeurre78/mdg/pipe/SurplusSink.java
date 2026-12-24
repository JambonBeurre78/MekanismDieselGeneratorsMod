package com.jambonbeurre78.mdg.pipe;

/**
 * A pipe end that takes only what the others leave (a flare, a KO drum, an engine burning a refinery's surplus fuel gas):
 * the pipe networks serve every other consumer first, then share what is left between these.
 */
public interface SurplusSink {
    boolean surplusOnly();
}
