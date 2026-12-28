package cn.zbx1425.mtrsteamloco.data;

import mtr.data.RailType;

/**
 * Read-only view of the rail connector's configured material. Implemented by
 * ItemRailModifierMixin so the client preview uses the same item as the server
 * connection without duplicating the modifier's private fields.
 */
public interface RailModifierAccess {
    RailType getPreviewRailType();

    boolean isPreviewOneWay();
}
