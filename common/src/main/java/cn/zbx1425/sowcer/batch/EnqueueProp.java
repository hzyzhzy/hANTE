package cn.zbx1425.sowcer.batch;

import cn.zbx1425.sowcer.vertex.VertAttrState;
import cn.zbx1425.sowcer.vertex.VertAttrType;
import org.lwjgl.opengl.GL33;

public class EnqueueProp {
    public static EnqueueProp DEFAULT = new EnqueueProp(null);

    public VertAttrState attrState;

    public EnqueueProp(VertAttrState attrState) {
        this.attrState = attrState;
    }
}
