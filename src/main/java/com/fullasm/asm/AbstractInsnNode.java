package com.fullasm.asm;

import java.util.ArrayList;
import java.util.List;

/**
 * Instruction IR: a doubly-linked list of instruction nodes representing a
 * method body. Each node keeps its {@code opcode}; operand-bearing nodes carry
 * their operands as fields. Labels are explicit nodes that serve as jump
 * targets and stack-map frame anchors, so the bytecode can be transformed
 * structurally and re-emitted with correct offsets.
 */
public abstract class AbstractInsnNode {

    public int opcode;
    public AbstractInsnNode next;
    public AbstractInsnNode prev;
    /** Source line if known, else -1. */
    public int line = -1;

    protected AbstractInsnNode(int opcode) {
        this.opcode = opcode;
    }

    /** Human-readable mnemonic for this opcode. */
    public String mnemonic() {
        return OpcodeNames.name(opcode);
    }

    // ---- Node types (nested to keep the IR in one file) ----

    /** A no-operand instruction: nop, aconst_null, iconst_*, aload_*, returns, etc. */
    public static final class Insn extends AbstractInsnNode {
        public Insn(int opcode) {
            super(opcode);
        }
    }

    /** bipush / sipush / newarray. */
    public static final class IntInsn extends AbstractInsnNode {
        public int operand;
        public IntInsn(int opcode, int operand) {
            super(opcode);
            this.operand = operand;
        }
    }

    /** iload/lload/fload/dload/aload/istore/.../ret. */
    public static final class VarInsn extends AbstractInsnNode {
        public int var;
        public VarInsn(int opcode, int var) {
            super(opcode);
            this.var = var;
        }
    }

    /** new / anewarray / checkcast / instanceof. */
    public static final class TypeInsn extends AbstractInsnNode {
        /** Internal class name. */
        public String desc;
        public TypeInsn(int opcode, String desc) {
            super(opcode);
            this.desc = desc;
        }
    }

    /** getfield/putfield/getstatic/putstatic. */
    public static final class FieldInsn extends AbstractInsnNode {
        public String owner;
        public String name;
        public String desc;
        public FieldInsn(int opcode, String owner, String name, String desc) {
            super(opcode);
            this.owner = owner;
            this.name = name;
            this.desc = desc;
        }
    }

    /** invokevirtual/invokespecial/invokestatic/invokeinterface. */
    public static final class MethodInsn extends AbstractInsnNode {
        public String owner;
        public String name;
        public String desc;
        public boolean itf;
        public MethodInsn(int opcode, String owner, String name, String desc, boolean itf) {
            super(opcode);
            this.owner = owner;
            this.name = name;
            this.desc = desc;
            this.itf = itf;
        }
    }

    /** invokedynamic. */
    public static final class InvokeDynamicInsn extends AbstractInsnNode {
        public String name;
        public String desc;
        public int bsmIndex;
        public Object[] bsmArgs;
        public InvokeDynamicInsn(String name, String desc, int bsmIndex, Object[] bsmArgs) {
            super(Opcodes.INVOKEDYNAMIC);
            this.name = name;
            this.desc = desc;
            this.bsmIndex = bsmIndex;
            this.bsmArgs = bsmArgs;
        }
    }

    /** goto / if* / jsr: target is a Label node. */
    public static final class JumpInsn extends AbstractInsnNode {
        public AbstractInsnNode target;
        public JumpInsn(int opcode, AbstractInsnNode target) {
            super(opcode);
            this.target = target;
        }
    }

    /** ldc / ldc_w / ldc2_w. */
    public static final class LdcInsn extends AbstractInsnNode {
        /** Integer, Float, Long, Double, String, ConstantPool.ClassRef,
         *  ConstantPool.Handle, ConstantPool.MethodTypeRef, ConstantPool.DynamicInfo. */
        public Object cst;
        public LdcInsn(int opcode, Object cst) {
            super(opcode);
            this.cst = cst;
        }
    }

    /** iinc. */
    public static final class IincInsn extends AbstractInsnNode {
        public int var;
        public int incr;
        public IincInsn(int var, int incr) {
            super(Opcodes.IINC);
            this.var = var;
            this.incr = incr;
        }
    }

    /** tableswitch. */
    public static final class TableSwitchInsn extends AbstractInsnNode {
        public int min;
        public int max;
        public AbstractInsnNode dflt;
        public List<AbstractInsnNode> labels;
        public TableSwitchInsn(int min, int max, AbstractInsnNode dflt, List<AbstractInsnNode> labels) {
            super(Opcodes.TABLESWITCH);
            this.min = min;
            this.max = max;
            this.dflt = dflt;
            this.labels = labels;
        }
    }

    /** lookupswitch. */
    public static final class LookupSwitchInsn extends AbstractInsnNode {
        public List<Integer> keys;
        public List<AbstractInsnNode> labels;
        public AbstractInsnNode dflt;
        public LookupSwitchInsn(List<Integer> keys, List<AbstractInsnNode> labels, AbstractInsnNode dflt) {
            super(Opcodes.LOOKUPSWITCH);
            this.keys = keys;
            this.labels = labels;
            this.dflt = dflt;
        }
    }

    /** multianewarray. */
    public static final class MultiANewArrayInsn extends AbstractInsnNode {
        public String desc;
        public int dims;
        public MultiANewArrayInsn(String desc, int dims) {
            super(Opcodes.MULTIANEWARRAY);
            this.desc = desc;
            this.dims = dims;
        }
    }

    /** A label: a jump target / frame anchor. */
    public static final class Label extends AbstractInsnNode {
        /** Set during emission. */
        public int position = -1;
        public Label() {
            super(-1);
        }
    }

    /** Line number table entry. */
    public static final class LineNumber extends AbstractInsnNode {
        public AbstractInsnNode start;
        public LineNumber(AbstractInsnNode start, int line) {
            super(-1);
            this.start = start;
            this.line = line;
        }
    }

    /** Stack map frame. */
    public static final class Frame extends AbstractInsnNode {
        public int type;
        public int localCount;
        public Object[] locals; // String (internal name), Integer (top/ONE?), null
        public int stackCount;
        public Object[] stack;
        public Frame(int type, int localCount, Object[] locals, int stackCount, Object[] stack) {
            super(-1);
            this.type = type;
            this.localCount = localCount;
            this.locals = locals;
            this.stackCount = stackCount;
            this.stack = stack;
        }
    }

    /** Iterate from a head label to the tail label (exclusive). */
    public static List<AbstractInsnNode> range(AbstractInsnNode head, AbstractInsnNode tail) {
        List<AbstractInsnNode> out = new ArrayList<AbstractInsnNode>();
        for (AbstractInsnNode n = head.next; n != null && n != tail; n = n.next) {
            out.add(n);
        }
        return out;
    }
}
