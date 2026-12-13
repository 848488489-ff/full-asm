package com.fullasm.classfile;

import com.fullasm.asm.AbstractInsnNode;
import com.fullasm.asm.Opcodes;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Writes a {@link ClassNode} back to class file bytes. The constant pool is
 * rebuilt from scratch (a pool builder interns every constant by value); the
 * instruction list is laid out and emitted with labels resolved to offsets.
 * Frames are preserved verbatim from the parsed {@code StackMapTable} (a
 * round-trip keeps them valid; the deobfuscator recomputes them when it edits
 * code).
 */
public final class ClassWriter {

    private final ClassNode cn;
    private final Pool pool = new Pool();

    private ClassWriter(ClassNode cn) {
        this.cn = cn;
    }

    public static byte[] write(ClassNode cn) {
        return new ClassWriter(cn).writeClass();
    }

    // ---- constant pool builder ----

    private static final class Pool {
        final List<Object> entries = new ArrayList<Object>(); // index 0 unused -> store null
        final Map<String, Integer> utf8 = new HashMap<String, Integer>();
        final Map<String, Integer> cls = new HashMap<String, Integer>();
        final Map<String, Integer> strings = new HashMap<String, Integer>();
        final Map<String, Integer> refs = new HashMap<String, Integer>();
        final Map<String, Integer> nat = new HashMap<String, Integer>();
        final Map<Object, Integer> numbers = new HashMap<Object, Integer>();
        final Map<String, Integer> handles = new HashMap<String, Integer>();
        final Map<String, Integer> methodTypes = new HashMap<String, Integer>();
        final Map<String, Integer> indys = new HashMap<String, Integer>();

        Pool() {
            entries.add(null); // slot 0
        }

        int utf8(String s) {
            Integer i = utf8.get(s);
            if (i == null) {
                i = Integer.valueOf(entries.size());
                utf8.put(s, i);
                entries.add(s);
            }
            return i.intValue();
        }

        int cls(String internalName) {
            Integer i = cls.get(internalName);
            if (i == null) {
                int u = utf8(internalName);
                i = Integer.valueOf(entries.size());
                cls.put(internalName, i);
                entries.add(new int[]{7, u});
            }
            return i.intValue();
        }

        int str(String value) {
            Integer i = strings.get(value);
            if (i == null) {
                int u = utf8(value);
                i = Integer.valueOf(entries.size());
                strings.put(value, i);
                entries.add(new int[]{8, u});
            }
            return i.intValue();
        }

        int number(Object value) {
            Object key;
            if (value instanceof Integer) {
                key = "I" + value;
            } else if (value instanceof Float) {
                key = "F" + Float.floatToRawIntBits(((Float) value).floatValue());
            } else if (value instanceof Long) {
                key = "J" + value;
            } else {
                key = "D" + Double.doubleToRawLongBits(((Double) value).doubleValue());
            }
            Integer i = numbers.get(key);
            if (i != null) {
                return i.intValue();
            }
            if (value instanceof Integer) {
                i = Integer.valueOf(entries.size());
                entries.add(new Object[]{3, value});
            } else if (value instanceof Float) {
                i = Integer.valueOf(entries.size());
                entries.add(new Object[]{4, value});
            } else if (value instanceof Long) {
                i = Integer.valueOf(entries.size());
                entries.add(new Object[]{5, value});
                entries.add(null); // second slot of a Long constant
            } else {
                i = Integer.valueOf(entries.size());
                entries.add(new Object[]{6, value});
                entries.add(null); // second slot of a Double constant
            }
            numbers.put(key, i);
            return i.intValue();
        }

        int nat(String name, String desc) {
            String key = name + '\u0000' + desc;
            Integer i = nat.get(key);
            if (i == null) {
                int n = utf8(name);
                int d = utf8(desc);
                i = Integer.valueOf(entries.size());
                nat.put(key, i);
                entries.add(new int[]{12, n, d});
            }
            return i.intValue();
        }

        int ref(int tag, String owner, String name, String desc) {
            String key = tag + ":" + owner + ':' + name + ':' + desc;
            Integer i = refs.get(key);
            if (i == null) {
                int c = cls(owner);
                int nt = nat(name, desc);
                i = Integer.valueOf(entries.size());
                refs.put(key, i);
                entries.add(new int[]{tag, c, nt});
            }
            return i.intValue();
        }

        int methodHandle(int kind, int refIdx) {
            String key = kind + ":" + refIdx;
            Integer i = handles.get(key);
            if (i == null) {
                i = Integer.valueOf(entries.size());
                entries.add(new Object[]{15, kind, refIdx});
                handles.put(key, i);
            }
            return i.intValue();
        }

        int methodType(String desc) {
            Integer i = methodTypes.get(desc);
            if (i == null) {
                int u = utf8(desc);
                i = Integer.valueOf(entries.size());
                entries.add(new int[]{16, u});
                methodTypes.put(desc, i);
            }
            return i.intValue();
        }

        int invokedynamic(int bsmIdx, String name, String desc) {
            String key = bsmIdx + ":" + name + '\u0000' + desc;
            Integer i = indys.get(key);
            if (i == null) {
                int nt = nat(name, desc);
                i = Integer.valueOf(entries.size());
                entries.add(new int[]{18, bsmIdx, nt});
                indys.put(key, i);
            }
            return i.intValue();
        }
    }

    // ---- collect pass ----

    private void collect() {
        pool.cls(cn.thisName);
        if (cn.superName != null) {
            pool.cls(cn.superName);
        }
        for (String i : cn.interfaces) {
            pool.cls(i);
        }
        if (cn.sourceFile != null) {
            pool.utf8(cn.sourceFile);
            pool.utf8("SourceFile");
        }
        if (cn.signature != null) {
            pool.utf8(cn.signature);
            pool.utf8("Signature");
        }
        for (ClassNode.Attr a : cn.attrs) {
            pool.utf8(a.name);
        }
        if (cn.bootstrapMethods != null) {
            pool.utf8("BootstrapMethods");
            for (ClassNode.BootstrapMethod bm : cn.bootstrapMethods) {
                bootstrapHandle(bm);
                for (Object[] arg : bm.args) {
                    bootstrapArgIdx(arg);
                }
            }
        }
        if (cn.innerClasses != null) {
            pool.utf8("InnerClasses");
            for (Object[] ic : cn.innerClasses) {
                pool.cls((String) ic[0]);
                if (ic[1] != null) {
                    pool.cls((String) ic[1]);
                }
                if (ic[2] != null) {
                    pool.utf8((String) ic[2]);
                }
            }
        }
        if (cn.nestHost != null) {
            pool.utf8("NestHost");
            pool.cls(cn.nestHost);
        }
        if (cn.nestMembers != null) {
            pool.utf8("NestMembers");
            for (String m : cn.nestMembers) {
                pool.cls(m);
            }
        }
        if (cn.enclosingMethod != null) {
            pool.utf8("EnclosingMethod");
            pool.cls((String) cn.enclosingMethod[0]);
            if (cn.enclosingMethod[1] != null) {
                pool.utf8((String) cn.enclosingMethod[1]);
                pool.utf8((String) cn.enclosingMethod[2]);
            }
        }
        if (cn.permittedSubclasses != null) {
            pool.utf8("PermittedSubclasses");
            for (String s : cn.permittedSubclasses) {
                pool.cls(s);
            }
        }
        if (cn.modulePackages != null) {
            pool.utf8("ModulePackages");
            for (String s : cn.modulePackages) {
                pool.cls(s);
            }
        }
        if (cn.moduleMainClass != null) {
            pool.utf8("ModuleMainClass");
            pool.cls(cn.moduleMainClass);
        }
        if (cn.recordComponents != null) {
            pool.utf8("Record");
            for (Object[] rc : cn.recordComponents) {
                pool.utf8((String) rc[0]);
                pool.utf8((String) rc[1]);
                @SuppressWarnings("unchecked")
                List<ClassNode.Attr> attrs = (List<ClassNode.Attr>) rc[2];
                for (ClassNode.Attr a : attrs) {
                    pool.utf8(a.name);
                }
                if (rc.length > 3 && rc[3] != null) {
                    pool.utf8("Signature");
                    pool.utf8((String) rc[3]);
                }
            }
        }
        if (cn.visibleAnnotations != null) {
            pool.utf8("RuntimeVisibleAnnotations");
            for (ClassNode.AnnotationNode an : cn.visibleAnnotations) {
                collectAnnotation(an);
            }
        }
        if (cn.invisibleAnnotations != null) {
            pool.utf8("RuntimeInvisibleAnnotations");
            for (ClassNode.AnnotationNode an : cn.invisibleAnnotations) {
                collectAnnotation(an);
            }
        }
        for (ClassNode.FieldNode f : cn.fields) {
            pool.utf8(f.name);
            pool.utf8(f.desc);
            if (f.value instanceof Integer || f.value instanceof Float
                    || f.value instanceof Long || f.value instanceof Double) {
                pool.number(f.value);
            } else if (f.value instanceof String) {
                pool.str((String) f.value);
            }
            if (f.value != null) {
                pool.utf8("ConstantValue");
            }
            if (f.signature != null) {
                pool.utf8(f.signature);
                pool.utf8("Signature");
            }
            if (f.visibleAnnotations != null) {
                pool.utf8("RuntimeVisibleAnnotations");
                for (ClassNode.AnnotationNode an : f.visibleAnnotations) {
                    collectAnnotation(an);
                }
            }
            if (f.invisibleAnnotations != null) {
                pool.utf8("RuntimeInvisibleAnnotations");
                for (ClassNode.AnnotationNode an : f.invisibleAnnotations) {
                    collectAnnotation(an);
                }
            }
            for (ClassNode.Attr a : f.attrs) {
                pool.utf8(a.name);
            }
        }
        for (ClassNode.MethodNode m : cn.methods) {
            pool.utf8(m.name);
            pool.utf8(m.desc);
            pool.utf8("Code");
            if (!m.exceptions.isEmpty()) {
                pool.utf8("Exceptions");
            }
            if (m.signature != null) {
                pool.utf8(m.signature);
                pool.utf8("Signature");
            }
            if (!m.lineTable.isEmpty()) {
                pool.utf8("LineNumberTable");
            }
            if (!m.localVars.isEmpty()) {
                pool.utf8("LocalVariableTable");
                for (Object[] lv : m.localVars) {
                    pool.utf8((String) lv[2]);
                    pool.utf8((String) lv[3]);
                }
            }
            if (!m.localVarTypes.isEmpty()) {
                pool.utf8("LocalVariableTypeTable");
                for (Object[] lv : m.localVarTypes) {
                    pool.utf8((String) lv[2]);
                    pool.utf8((String) lv[3]);
                }
            }
            if (m.stackMapRaw != null) {
                pool.utf8("StackMapTable");
            }
            if (m.frames != null) {
                pool.utf8("StackMapTable");
                for (Object[] fr : m.frames) {
                    @SuppressWarnings("unchecked")
                    List<String> locals = (List<String>) fr[1];
                    @SuppressWarnings("unchecked")
                    List<String> stack = (List<String>) fr[2];
                    for (String v : locals) {
                        collectVerif(v);
                    }
                    for (String v : stack) {
                        collectVerif(v);
                    }
                }
            }
            for (String e : m.exceptions) {
                pool.cls(e);
            }
            for (Object[] tc : m.tryCatch) {
                String type = (String) tc[3];
                if (type != null) {
                    pool.cls(type);
                }
            }
            for (ClassNode.Attr a : m.codeAttrs) {
                pool.utf8(a.name);
            }
            if (m.visibleAnnotations != null) {
                pool.utf8("RuntimeVisibleAnnotations");
                for (ClassNode.AnnotationNode an : m.visibleAnnotations) {
                    collectAnnotation(an);
                }
            }
            if (m.invisibleAnnotations != null) {
                pool.utf8("RuntimeInvisibleAnnotations");
                for (ClassNode.AnnotationNode an : m.invisibleAnnotations) {
                    collectAnnotation(an);
                }
            }
            if (m.visibleParamAnnotations != null) {
                pool.utf8("RuntimeVisibleParameterAnnotations");
                for (List<ClassNode.AnnotationNode> inner : m.visibleParamAnnotations) {
                    for (ClassNode.AnnotationNode an : inner) {
                        collectAnnotation(an);
                    }
                }
            }
            if (m.invisibleParamAnnotations != null) {
                pool.utf8("RuntimeInvisibleParameterAnnotations");
                for (List<ClassNode.AnnotationNode> inner : m.invisibleParamAnnotations) {
                    for (ClassNode.AnnotationNode an : inner) {
                        collectAnnotation(an);
                    }
                }
            }
            if (m.annotationDefault != null) {
                pool.utf8("AnnotationDefault");
                collectElementValue(m.annotationDefault);
            }
            if (m.insns != null) {
                for (AbstractInsnNode n = m.insns.head().next; n != m.insns.tail(); n = n.next) {
                    collectInsn(n);
                }
            }
        }
    }

    private void collectInsn(AbstractInsnNode n) {
        if (n instanceof AbstractInsnNode.TypeInsn) {
            pool.cls(((AbstractInsnNode.TypeInsn) n).desc);
        } else if (n instanceof AbstractInsnNode.FieldInsn) {
            AbstractInsnNode.FieldInsn f = (AbstractInsnNode.FieldInsn) n;
            pool.ref(9, f.owner, f.name, f.desc);
        } else if (n instanceof AbstractInsnNode.MethodInsn) {
            AbstractInsnNode.MethodInsn m = (AbstractInsnNode.MethodInsn) n;
            pool.ref(m.itf ? 11 : 10, m.owner, m.name, m.desc);
        } else if (n instanceof AbstractInsnNode.InvokeDynamicInsn) {
            AbstractInsnNode.InvokeDynamicInsn d = (AbstractInsnNode.InvokeDynamicInsn) n;
            pool.invokedynamic(d.bsmIndex, d.name, d.desc);
        } else if (n instanceof AbstractInsnNode.LdcInsn) {
            Object c = ((AbstractInsnNode.LdcInsn) n).cst;
            if (c instanceof Integer || c instanceof Float || c instanceof Long
                    || c instanceof Double) {
                pool.number(c);
            } else if (c instanceof String) {
                pool.str((String) c);
            } else if (c instanceof com.fullasm.classfile.ClassParser.HandleValue) {
                com.fullasm.classfile.ClassParser.HandleValue h =
                        (com.fullasm.classfile.ClassParser.HandleValue) c;
                pool.methodHandle(h.kind, pool.ref(10, h.owner, h.name, h.desc));
            } else if (c instanceof com.fullasm.classfile.ClassParser.ClassValue) {
                pool.cls(((com.fullasm.classfile.ClassParser.ClassValue) c).name);
            } else if (c instanceof com.fullasm.classfile.ClassParser.MethodTypeValue) {
                pool.methodType(((com.fullasm.classfile.ClassParser.MethodTypeValue) c).desc);
            } else if (c instanceof String) {
                pool.str((String) c);
            }
        } else if (n instanceof AbstractInsnNode.MultiANewArrayInsn) {
            pool.cls(((AbstractInsnNode.MultiANewArrayInsn) n).desc);
        }
    }

    private void collectVerif(String v) {
        if (v.startsWith("L")) {
            pool.cls(v.substring(1));
        }
    }

    private void collectAnnotation(ClassNode.AnnotationNode an) {
        pool.utf8(an.desc);
        for (Object[] v : an.values) {
            pool.utf8((String) v[0]);
            collectElementValue(v[1]);
        }
    }

    private void collectElementValue(Object v) {
        if (v instanceof String) {
            pool.utf8((String) v);
        } else if (v instanceof Byte) {
            pool.number(Integer.valueOf(((Byte) v).intValue()));
        } else if (v instanceof Character) {
            pool.number(Integer.valueOf(((Character) v).charValue()));
        } else if (v instanceof Short) {
            pool.number(Integer.valueOf(((Short) v).intValue()));
        } else if (v instanceof Boolean) {
            pool.number(Integer.valueOf(((Boolean) v).booleanValue() ? 1 : 0));
        } else if (v instanceof Integer || v instanceof Float
                || v instanceof Long || v instanceof Double) {
            pool.number(v);
        } else if (v instanceof Object[]) {
            Object[] o = (Object[]) v;
            if (o.length == 3 && ((Character) o[0]).charValue() == 'e') {
                pool.utf8((String) o[1]);
                pool.utf8((String) o[2]);
            } else if (o.length == 2 && ((Character) o[0]).charValue() == 'c') {
                pool.utf8((String) o[1]);
            }
        } else if (v instanceof ClassNode.AnnotationNode) {
            collectAnnotation((ClassNode.AnnotationNode) v);
        } else if (v instanceof java.util.List) {
            for (Object x : (java.util.List<?>) v) {
                collectElementValue(x);
            }
        }
    }

    private void writeAnnotation(DataOut ad, ClassNode.AnnotationNode an) {
        ad.u2(pool.utf8(an.desc));
        ad.u2(an.values.size());
        for (Object[] v : an.values) {
            ad.u2(pool.utf8((String) v[0]));
            writeElementValue(ad, v[1]);
        }
    }

    private void writeElementValue(DataOut ad, Object v) {
        if (v instanceof String) {
            ad.u1('s');
            ad.u2(pool.utf8((String) v));
        } else if (v instanceof Byte) {
            ad.u1('B');
            ad.u2(pool.number(Integer.valueOf(((Byte) v).intValue())));
        } else if (v instanceof Character) {
            ad.u1('C');
            ad.u2(pool.number(Integer.valueOf(((Character) v).charValue())));
        } else if (v instanceof Short) {
            ad.u1('S');
            ad.u2(pool.number(Integer.valueOf(((Short) v).intValue())));
        } else if (v instanceof Boolean) {
            ad.u1('Z');
            ad.u2(pool.number(Integer.valueOf(((Boolean) v).booleanValue() ? 1 : 0)));
        } else if (v instanceof Integer) {
            ad.u1('I');
            ad.u2(pool.number(v));
        } else if (v instanceof Float) {
            ad.u1('F');
            ad.u2(pool.number(v));
        } else if (v instanceof Long) {
            ad.u1('J');
            ad.u2(pool.number(v));
        } else if (v instanceof Double) {
            ad.u1('D');
            ad.u2(pool.number(v));
        } else if (v instanceof Object[]) {
            Object[] o = (Object[]) v;
            char tag = ((Character) o[0]).charValue();
            if (tag == 'e') {
                ad.u1('e');
                ad.u2(pool.utf8((String) o[1]));
                ad.u2(pool.utf8((String) o[2]));
            } else if (tag == 'c') {
                ad.u1('c');
                ad.u2(pool.utf8((String) o[1]));
            } else {
                throw new IllegalStateException("bad annotation obj tag " + tag);
            }
        } else if (v instanceof ClassNode.AnnotationNode) {
            ad.u1('@');
            writeAnnotation(ad, (ClassNode.AnnotationNode) v);
        } else if (v instanceof java.util.List) {
            ad.u1('[');
            java.util.List<?> list = (java.util.List<?>) v;
            ad.u2(list.size());
            for (Object x : list) {
                writeElementValue(ad, x);
            }
        } else {
            throw new IllegalStateException("bad annotation value " + v);
        }
    }

    private byte[] annotationAttr(List<ClassNode.AnnotationNode> list) {
        java.io.ByteArrayOutputStream ab = new java.io.ByteArrayOutputStream();
        DataOut ad = new DataOut(ab);
        ad.u2(list.size());
        for (ClassNode.AnnotationNode an : list) {
            writeAnnotation(ad, an);
        }
        return ab.toByteArray();
    }

    private byte[] paramAnnotationAttr(List<List<ClassNode.AnnotationNode>> list) {
        java.io.ByteArrayOutputStream ab = new java.io.ByteArrayOutputStream();
        DataOut ad = new DataOut(ab);
        ad.u1(list.size());
        for (List<ClassNode.AnnotationNode> inner : list) {
            ad.u2(inner.size());
            for (ClassNode.AnnotationNode an : inner) {
                writeAnnotation(ad, an);
            }
        }
        return ab.toByteArray();
    }

    private int bootstrapHandle(ClassNode.BootstrapMethod bm) {
        int tag = bm.handleKind <= 4 ? 9 : (bm.handleKind == 9 ? 11 : 10);
        return pool.methodHandle(bm.handleKind, pool.ref(tag, bm.owner, bm.name, bm.desc));
    }

    private int bootstrapArgIdx(Object[] arg) {
        int tag = ((Integer) arg[0]).intValue();
        Object v = arg[1];
        switch (tag) {
            case 3: case 4: case 5: case 6:
                return pool.number(v);
            case 7:
                return pool.cls((String) v);
            case 8:
                return pool.str((String) v);
            case 15: {
                com.fullasm.classfile.ClassParser.HandleValue h =
                        (com.fullasm.classfile.ClassParser.HandleValue) v;
                int rt = h.kind <= 4 ? 9 : (h.kind == 9 ? 11 : 10);
                return pool.methodHandle(h.kind, pool.ref(rt, h.owner, h.name, h.desc));
            }
            case 16:
                return pool.methodType((String) v);
            default:
                throw new IllegalStateException("bad bootstrap arg tag " + tag);
        }
    }

    private byte[] bootstrapMethods() {
        java.io.ByteArrayOutputStream ab = new java.io.ByteArrayOutputStream();
        DataOut ad = new DataOut(ab);
        ad.u2(cn.bootstrapMethods.size());
        for (ClassNode.BootstrapMethod bm : cn.bootstrapMethods) {
            ad.u2(bootstrapHandle(bm));
            ad.u2(bm.args.size());
            for (Object[] arg : bm.args) {
                ad.u2(bootstrapArgIdx(arg));
            }
        }
        return ab.toByteArray();
    }

    // ---- write pass ----

    private byte[] writeClass() {
        collect();
        // Phase 1: fill the constant pool by generating every body (discarded).
        java.io.ByteArrayOutputStream dummy = new java.io.ByteArrayOutputStream();
        writeBody(new DataOut(dummy));
        java.io.ByteArrayOutputStream buf = new java.io.ByteArrayOutputStream();
        DataOut d = new DataOut(buf);
        d.u4(0xCAFEBABE);
        d.u2(cn.minor);
        d.u2(cn.version);
        writePool(d);
        writeBody(d);
        return buf.toByteArray();
    }

    /** Emit access flags through class attributes into d. */
    private void writeBody(DataOut d) {
        d.u2(cn.access);
        d.u2(pool.cls(cn.thisName));
        d.u2(cn.superName == null ? 0 : pool.cls(cn.superName));
        d.u2(cn.interfaces.size());
        for (String i : cn.interfaces) {
            d.u2(pool.cls(i));
        }
        d.u2(cn.fields.size());
        for (ClassNode.FieldNode f : cn.fields) {
            writeField(d, f);
        }
        d.u2(cn.methods.size());
        for (ClassNode.MethodNode m : cn.methods) {
            writeMethod(d, m);
        }
        // class attributes: SourceFile/Signature re-derived, then verbatim attrs
        List<ClassNode.Attr> clsAttrs = new ArrayList<ClassNode.Attr>();
        if (cn.sourceFile != null) {
            java.io.ByteArrayOutputStream ab = new java.io.ByteArrayOutputStream();
            DataOut ad = new DataOut(ab);
            ad.u2(pool.utf8(cn.sourceFile));
            clsAttrs.add(new ClassNode.Attr("SourceFile", ab.toByteArray()));
        }
        if (cn.signature != null) {
            java.io.ByteArrayOutputStream ab = new java.io.ByteArrayOutputStream();
            DataOut ad = new DataOut(ab);
            ad.u2(pool.utf8(cn.signature));
            clsAttrs.add(new ClassNode.Attr("Signature", ab.toByteArray()));
        }
        if (cn.bootstrapMethods != null) {
            clsAttrs.add(new ClassNode.Attr("BootstrapMethods", bootstrapMethods()));
        }
        if (cn.innerClasses != null) {
            java.io.ByteArrayOutputStream ab = new java.io.ByteArrayOutputStream();
            DataOut ad = new DataOut(ab);
            ad.u2(cn.innerClasses.size());
            for (Object[] ic : cn.innerClasses) {
                ad.u2(pool.cls((String) ic[0]));
                ad.u2(ic[1] == null ? 0 : pool.cls((String) ic[1]));
                ad.u2(ic[2] == null ? 0 : pool.utf8((String) ic[2]));
                ad.u2(((Integer) ic[3]).intValue());
            }
            clsAttrs.add(new ClassNode.Attr("InnerClasses", ab.toByteArray()));
        }
        if (cn.nestHost != null) {
            java.io.ByteArrayOutputStream ab = new java.io.ByteArrayOutputStream();
            DataOut ad = new DataOut(ab);
            ad.u2(pool.cls(cn.nestHost));
            clsAttrs.add(new ClassNode.Attr("NestHost", ab.toByteArray()));
        }
        if (cn.nestMembers != null) {
            java.io.ByteArrayOutputStream ab = new java.io.ByteArrayOutputStream();
            DataOut ad = new DataOut(ab);
            ad.u2(cn.nestMembers.size());
            for (String m : cn.nestMembers) {
                ad.u2(pool.cls(m));
            }
            clsAttrs.add(new ClassNode.Attr("NestMembers", ab.toByteArray()));
        }
        if (cn.enclosingMethod != null) {
            java.io.ByteArrayOutputStream ab = new java.io.ByteArrayOutputStream();
            DataOut ad = new DataOut(ab);
            ad.u2(pool.cls((String) cn.enclosingMethod[0]));
            if (cn.enclosingMethod[1] == null) {
                ad.u2(0);
            } else {
                ad.u2(pool.nat((String) cn.enclosingMethod[1], (String) cn.enclosingMethod[2]));
            }
            clsAttrs.add(new ClassNode.Attr("EnclosingMethod", ab.toByteArray()));
        }
        if (cn.permittedSubclasses != null) {
            java.io.ByteArrayOutputStream ab = new java.io.ByteArrayOutputStream();
            DataOut ad = new DataOut(ab);
            ad.u2(cn.permittedSubclasses.size());
            for (String s : cn.permittedSubclasses) {
                ad.u2(pool.cls(s));
            }
            clsAttrs.add(new ClassNode.Attr("PermittedSubclasses", ab.toByteArray()));
        }
        if (cn.modulePackages != null) {
            java.io.ByteArrayOutputStream ab = new java.io.ByteArrayOutputStream();
            DataOut ad = new DataOut(ab);
            ad.u2(cn.modulePackages.size());
            for (String s : cn.modulePackages) {
                ad.u2(pool.cls(s));
            }
            clsAttrs.add(new ClassNode.Attr("ModulePackages", ab.toByteArray()));
        }
        if (cn.moduleMainClass != null) {
            java.io.ByteArrayOutputStream ab = new java.io.ByteArrayOutputStream();
            DataOut ad = new DataOut(ab);
            ad.u2(pool.cls(cn.moduleMainClass));
            clsAttrs.add(new ClassNode.Attr("ModuleMainClass", ab.toByteArray()));
        }
        if (cn.recordComponents != null) {
            java.io.ByteArrayOutputStream ab = new java.io.ByteArrayOutputStream();
            DataOut ad = new DataOut(ab);
            ad.u2(cn.recordComponents.size());
            for (Object[] rc : cn.recordComponents) {
                ad.u2(pool.utf8((String) rc[0]));
                ad.u2(pool.utf8((String) rc[1]));
                @SuppressWarnings("unchecked")
                List<ClassNode.Attr> attrs = (List<ClassNode.Attr>) rc[2];
                String sig = rc.length > 3 ? (String) rc[3] : null;
                int n = attrs.size() + (sig != null ? 1 : 0);
                ad.u2(n);
                if (sig != null) {
                    ad.u2(pool.utf8("Signature"));
                    ad.u4(2);
                    ad.u2(pool.utf8(sig));
                }
                for (ClassNode.Attr a : attrs) {
                    ad.u2(pool.utf8(a.name));
                    ad.u4(a.data.length);
                    ad.bytes(a.data);
                }
            }
            clsAttrs.add(new ClassNode.Attr("Record", ab.toByteArray()));
        }
        if (cn.visibleAnnotations != null) {
            clsAttrs.add(new ClassNode.Attr("RuntimeVisibleAnnotations",
                    annotationAttr(cn.visibleAnnotations)));
        }
        if (cn.invisibleAnnotations != null) {
            clsAttrs.add(new ClassNode.Attr("RuntimeInvisibleAnnotations",
                    annotationAttr(cn.invisibleAnnotations)));
        }
        clsAttrs.addAll(cn.attrs);
        d.u2(clsAttrs.size());
        for (ClassNode.Attr a : clsAttrs) {
            d.u2(pool.utf8(a.name));
            d.u4(a.data.length);
            d.bytes(a.data);
        }
    }

    private void writePool(DataOut d) {
        d.u2(pool.entries.size());
        for (int i = 1; i < pool.entries.size(); i++) {
            Object e = pool.entries.get(i);
            if (e == null) {
                continue; // second (unused) slot of a Long/Double constant
            }
            if (e instanceof String) {
                d.u1(1);
                byte[] mb = encodeMutf8((String) e);
                d.u2(mb.length);
                d.bytes(mb);
            } else if (e instanceof int[]) {
                int[] a = (int[]) e;
                d.u1(a[0]);
                if (a[0] == 7 || a[0] == 16 || a[0] == 19 || a[0] == 20) {
                    d.u2(a[1]);
                } else if (a[0] == 8) {
                    d.u2(a[1]);
                } else if (a[0] == 12) {
                    d.u2(a[1]);
                    d.u2(a[2]);
                } else if (a[0] == 9 || a[0] == 10 || a[0] == 11 || a[0] == 18) {
                    d.u2(a[1]);
                    d.u2(a[2]);
                } else {
                    throw new IllegalStateException("bad int[] tag " + a[0]);
                }
            } else if (e instanceof Object[]) {
                Object[] a = (Object[]) e;
                int tag = ((Number) a[0]).intValue();
                d.u1(tag);
                if (tag == 3 || tag == 4) {
                    Number v = (Number) a[1];
                    d.u4(v instanceof Integer ? ((Integer) v).intValue()
                            : Float.floatToRawIntBits(((Float) v).floatValue()));
                } else if (tag == 5) {
                    long v = ((Long) a[1]).longValue();
                    d.u4((int) (v >> 32));
                    d.u4((int) v);
                } else if (tag == 6) {
                    long v = Double.doubleToRawLongBits(((Double) a[1]).doubleValue());
                    d.u4((int) (v >> 32));
                    d.u4((int) v);
                } else if (tag == 15) {
                    d.u1(((Number) a[1]).intValue());
                    d.u2(((Number) a[2]).intValue());
                } else {
                    throw new IllegalStateException("bad Object[] tag " + tag);
                }
            }
        }
    }

    private void writeField(DataOut d, ClassNode.FieldNode f) {
        d.u2(f.access);
        d.u2(pool.utf8(f.name));
        d.u2(pool.utf8(f.desc));
        List<ClassNode.Attr> attrs = new ArrayList<ClassNode.Attr>();
        if (f.value != null) {
            java.io.ByteArrayOutputStream ab = new java.io.ByteArrayOutputStream();
            DataOut ad = new DataOut(ab);
            if (f.value instanceof Integer || f.value instanceof Float
                    || f.value instanceof Long || f.value instanceof Double) {
                ad.u2(pool.number(f.value));
            } else if (f.value instanceof String) {
                ad.u2(pool.str((String) f.value));
            }
            attrs.add(new ClassNode.Attr("ConstantValue", ab.toByteArray()));
        }
        if (f.signature != null) {
            java.io.ByteArrayOutputStream ab = new java.io.ByteArrayOutputStream();
            DataOut ad = new DataOut(ab);
            int si = pool.utf8(f.signature);
            if (System.getProperty("fjd.dbg") != null) {
                System.err.println("DBG field sig idx=" + si + " str=" + f.signature);
            }
            ad.u2(si);
            attrs.add(new ClassNode.Attr("Signature", ab.toByteArray()));
        }
        if (f.visibleAnnotations != null) {
            attrs.add(new ClassNode.Attr("RuntimeVisibleAnnotations",
                    annotationAttr(f.visibleAnnotations)));
        }
        if (f.invisibleAnnotations != null) {
            attrs.add(new ClassNode.Attr("RuntimeInvisibleAnnotations",
                    annotationAttr(f.invisibleAnnotations)));
        }
        attrs.addAll(f.attrs);
        d.u2(attrs.size());
        for (ClassNode.Attr a : attrs) {
            d.u2(pool.utf8(a.name));
            d.u4(a.data.length);
            d.bytes(a.data);
        }
    }

    private void writeMethod(DataOut d, ClassNode.MethodNode m) {
        d.u2(m.access);
        d.u2(pool.utf8(m.name));
        d.u2(pool.utf8(m.desc));
        List<ClassNode.Attr> attrs = new ArrayList<ClassNode.Attr>();
        if (m.insns != null) {
            attrs.add(new ClassNode.Attr("Code", writeCode(m)));
        }
        if (m.signature != null) {
            java.io.ByteArrayOutputStream ab = new java.io.ByteArrayOutputStream();
            DataOut ad = new DataOut(ab);
            int si = pool.utf8(m.signature);
            if (System.getProperty("fjd.dbg") != null) {
                System.err.println("DBG method sig idx=" + si + " str=" + m.signature
                        + " name=" + m.name);
            }
            ad.u2(si);
            attrs.add(new ClassNode.Attr("Signature", ab.toByteArray()));
        }
        if (!m.exceptions.isEmpty()) {
            java.io.ByteArrayOutputStream ab = new java.io.ByteArrayOutputStream();
            DataOut ad = new DataOut(ab);
            ad.u2(m.exceptions.size());
            for (String e : m.exceptions) {
                ad.u2(pool.cls(e));
            }
            attrs.add(new ClassNode.Attr("Exceptions", ab.toByteArray()));
        }
        if (m.visibleAnnotations != null) {
            attrs.add(new ClassNode.Attr("RuntimeVisibleAnnotations",
                    annotationAttr(m.visibleAnnotations)));
        }
        if (m.invisibleAnnotations != null) {
            attrs.add(new ClassNode.Attr("RuntimeInvisibleAnnotations",
                    annotationAttr(m.invisibleAnnotations)));
        }
        if (m.visibleParamAnnotations != null) {
            attrs.add(new ClassNode.Attr("RuntimeVisibleParameterAnnotations",
                    paramAnnotationAttr(m.visibleParamAnnotations)));
        }
        if (m.invisibleParamAnnotations != null) {
            attrs.add(new ClassNode.Attr("RuntimeInvisibleParameterAnnotations",
                    paramAnnotationAttr(m.invisibleParamAnnotations)));
        }
        if (m.annotationDefault != null) {
            java.io.ByteArrayOutputStream ab = new java.io.ByteArrayOutputStream();
            DataOut ad = new DataOut(ab);
            writeElementValue(ad, m.annotationDefault);
            attrs.add(new ClassNode.Attr("AnnotationDefault", ab.toByteArray()));
        }
        attrs.addAll(m.codeAttrs);
        d.u2(attrs.size());
        for (ClassNode.Attr a : attrs) {
            d.u2(pool.utf8(a.name));
            d.u4(a.data.length);
            d.bytes(a.data);
        }
    }

    // ---- code emission ----

    private byte[] writeCode(ClassNode.MethodNode m) {
        List<AbstractInsnNode> insns = m.insns.instructions();
        Map<AbstractInsnNode, Integer> labelPos = new HashMap<AbstractInsnNode, Integer>();
        // layout pass
        Map<AbstractInsnNode, Integer> insnOffset = new HashMap<AbstractInsnNode, Integer>();
        int offset = 0;
        for (AbstractInsnNode n : insns) {
            if (n instanceof AbstractInsnNode.Label) {
                labelPos.put(n, Integer.valueOf(offset));
                continue;
            }
            insnOffset.put(n, Integer.valueOf(offset));
            offset += sizeOf(n, offset);
        }
        int codeLen = offset;
        // end-of-code sentinel anchor (LVT/try-catch ranges ending at codeLen)
        labelPos.put((AbstractInsnNode.Label) m.insns.tail(), Integer.valueOf(codeLen));
        java.io.ByteArrayOutputStream cb = new java.io.ByteArrayOutputStream(codeLen);
        DataOut cd = new DataOut(cb);
        for (AbstractInsnNode n : insns) {
            if (n instanceof AbstractInsnNode.Label) {
                continue;
            }
            emitInsn(cd, n, labelPos, insnOffset);
        }
        // exception table
        List<Object[]> exTable = new ArrayList<Object[]>();
        for (Object[] tc : m.tryCatch) {
            AbstractInsnNode s = (AbstractInsnNode) tc[0];
            AbstractInsnNode e = (AbstractInsnNode) tc[1];
            AbstractInsnNode h = (AbstractInsnNode) tc[2];
            String type = (String) tc[3];
            exTable.add(new Object[]{pos(s, labelPos), pos(e, labelPos),
                    pos(h, labelPos), type});
        }
        // assemble Code attribute
        java.io.ByteArrayOutputStream ab = new java.io.ByteArrayOutputStream();
        DataOut ad = new DataOut(ab);
        ad.u2(m.maxStack);
        ad.u2(m.maxLocals);
        ad.u4(codeLen);
        ad.bytes(cb.toByteArray());
        ad.u2(exTable.size());
        for (Object[] t : exTable) {
            ad.u2(((Integer) t[0]).intValue());
            ad.u2(((Integer) t[1]).intValue());
            ad.u2(((Integer) t[2]).intValue());
            ad.u2(t[3] == null ? 0 : pool.cls((String) t[3]));
        }
        // nested attributes
        List<ClassNode.Attr> codeAttrs = new ArrayList<ClassNode.Attr>();
        byte[] lnt = lineNumberTable(m, labelPos);
        if (lnt != null) {
            codeAttrs.add(new ClassNode.Attr("LineNumberTable", lnt));
        }
        byte[] lvt = localVarTable(m, labelPos);
        if (lvt != null) {
            codeAttrs.add(new ClassNode.Attr("LocalVariableTable", lvt));
        }
        byte[] lvtt = localVarTypeTable(m, labelPos);
        if (lvtt != null) {
            codeAttrs.add(new ClassNode.Attr("LocalVariableTypeTable", lvtt));
        }
        byte[] smt = stackMapTable(cn, m, labelPos);
        if (smt != null) {
            codeAttrs.add(new ClassNode.Attr("StackMapTable", smt));
        }
        codeAttrs.addAll(m.codeAttrs);
        ad.u2(codeAttrs.size());
        for (ClassNode.Attr a : codeAttrs) {
            ad.u2(pool.utf8(a.name));
            ad.u4(a.data.length);
            ad.bytes(a.data);
        }
        return ab.toByteArray();
    }

    /** Does this iinc need the WIDE (5-byte) form? */
    private static boolean iincWide(AbstractInsnNode.IincInsn i) {
        return i.var > 255 || i.incr < -128 || i.incr > 127;
    }

    private static int pos(AbstractInsnNode label, Map<AbstractInsnNode, Integer> labelPos) {
        Integer p = labelPos.get(label);
        return p == null ? 0 : p.intValue();
    }

    /** Byte size of an ldc / ldc_w / ldc2_w instruction, matching emitInsn. */
    private int ldcSize(AbstractInsnNode.LdcInsn n) {
        Object c = n.cst;
        if (c instanceof Long || c instanceof Double) {
            return 3;
        }
        return poolIdx(c) <= 255 ? 2 : 3;
    }

    /**
     * Public byte size of an instruction, for external consumers (offset maps
     * used by a static interpreter). Unlike {@link #sizeOf} this does not need
     * the write-back constant pool: ldc width is taken from the instruction's
     * original opcode.
     */
    public static int insnSize(AbstractInsnNode n, int offset) {
        int op = n.opcode;
        if (op < 0) {
            return 0;
        }
        // 1-byte opcodes: loads/stores 0-3, constants, stack ops, array ops,
        // returns, arraylength, athrow, monitor, etc.
        if ((op >= Opcodes.ILOAD_0 && op <= Opcodes.ALOAD_3)
                || (op >= Opcodes.ISTORE_0 && op <= Opcodes.ASTORE_3)
                || (op >= Opcodes.NOP && op <= Opcodes.DCONST_1)
                || (op >= Opcodes.IALOAD && op <= Opcodes.SALOAD)
                || (op >= Opcodes.IASTORE && op <= Opcodes.SASTORE)
                || (op >= Opcodes.POP && op <= Opcodes.RETURN)
                || op == Opcodes.ARRAYLENGTH || op == Opcodes.ATHROW
                || op == Opcodes.MONITORENTER || op == Opcodes.MONITOREXIT) {
            return 1;
        }
        switch (op) {
            case Opcodes.BIPUSH: case Opcodes.NEWARRAY:
            case Opcodes.ILOAD: case Opcodes.LLOAD: case Opcodes.FLOAD:
            case Opcodes.DLOAD: case Opcodes.ALOAD:
            case Opcodes.ISTORE: case Opcodes.LSTORE: case Opcodes.FSTORE:
            case Opcodes.DSTORE: case Opcodes.ASTORE:
            case Opcodes.RET:
            case Opcodes.LDC:
                return 2;
            case Opcodes.SIPUSH:
            case Opcodes.NEW: case Opcodes.ANEWARRAY:
            case Opcodes.CHECKCAST: case Opcodes.INSTANCEOF:
            case Opcodes.GETSTATIC: case Opcodes.PUTSTATIC:
            case Opcodes.GETFIELD: case Opcodes.PUTFIELD:
            case Opcodes.INVOKEVIRTUAL: case Opcodes.INVOKESPECIAL:
            case Opcodes.INVOKESTATIC:
            case Opcodes.LDC_W: case Opcodes.LDC2_W:
                return 3;
            case Opcodes.IINC:
                return iincWide((AbstractInsnNode.IincInsn) n) ? 6 : 3;
            case Opcodes.GOTO: case Opcodes.JSR:
            case Opcodes.IFEQ: case Opcodes.IFNE: case Opcodes.IFLT:
            case Opcodes.IFGE: case Opcodes.IFGT: case Opcodes.IFLE:
            case Opcodes.IF_ICMPEQ: case Opcodes.IF_ICMPNE:
            case Opcodes.IF_ICMPLT: case Opcodes.IF_ICMPGE:
            case Opcodes.IF_ICMPGT: case Opcodes.IF_ICMPLE:
            case Opcodes.IF_ACMPEQ: case Opcodes.IF_ACMPNE:
            case Opcodes.IFNULL: case Opcodes.IFNONNULL:
                return 3;
            case Opcodes.INVOKEINTERFACE:
            case Opcodes.INVOKEDYNAMIC:
            case Opcodes.GOTO_W: case Opcodes.JSR_W:
                return 5;
            case Opcodes.MULTIANEWARRAY:
                return 4;
            case Opcodes.TABLESWITCH: {
                int pad = (4 - ((offset + 1) & 3)) & 3;
                return 1 + pad + 12 + 4 * ((AbstractInsnNode.TableSwitchInsn) n).labels.size();
            }
            case Opcodes.LOOKUPSWITCH: {
                int pad = (4 - ((offset + 1) & 3)) & 3;
                return 1 + pad + 8 + 8 * ((AbstractInsnNode.LookupSwitchInsn) n).labels.size();
            }
            default:
                return 1;
        }
    }

    private int sizeOf(AbstractInsnNode n, int offset) {
        int op = n.opcode;
        // 1-byte load/store variants (ILOAD_0..ALOAD_3, ISTORE_0..ASTORE_3).
        if ((op >= Opcodes.ILOAD_0 && op <= Opcodes.ALOAD_3)
                || (op >= Opcodes.ISTORE_0 && op <= Opcodes.ASTORE_3)) {
            return 1;
        }
        switch (op) {
            case Opcodes.BIPUSH: case Opcodes.NEWARRAY:
            case Opcodes.ILOAD: case Opcodes.LLOAD: case Opcodes.FLOAD:
            case Opcodes.DLOAD: case Opcodes.ALOAD:
            case Opcodes.ISTORE: case Opcodes.LSTORE: case Opcodes.FSTORE:
            case Opcodes.DSTORE: case Opcodes.ASTORE:
            case Opcodes.RET:
                return 2;
            case Opcodes.SIPUSH:
            case Opcodes.NEW: case Opcodes.ANEWARRAY:
            case Opcodes.CHECKCAST: case Opcodes.INSTANCEOF:
            case Opcodes.GETSTATIC: case Opcodes.PUTSTATIC:
            case Opcodes.GETFIELD: case Opcodes.PUTFIELD:
            case Opcodes.INVOKEVIRTUAL: case Opcodes.INVOKESPECIAL:
            case Opcodes.INVOKESTATIC:
                return 3;
            case Opcodes.INVOKEINTERFACE:
                return 5;
            case Opcodes.INVOKEDYNAMIC:
                return 5;
            case Opcodes.LDC: case Opcodes.LDC_W: case Opcodes.LDC2_W:
                return ldcSize((AbstractInsnNode.LdcInsn) n);
            case Opcodes.IINC: {
                AbstractInsnNode.IincInsn i = (AbstractInsnNode.IincInsn) n;
                return iincWide(i) ? 6 : 3;
            }
            case Opcodes.MULTIANEWARRAY:
                return 4;
            case Opcodes.GOTO: case Opcodes.JSR:
            case Opcodes.IFEQ: case Opcodes.IFNE: case Opcodes.IFLT:
            case Opcodes.IFGE: case Opcodes.IFGT: case Opcodes.IFLE:
            case Opcodes.IF_ICMPEQ: case Opcodes.IF_ICMPNE:
            case Opcodes.IF_ICMPLT: case Opcodes.IF_ICMPGE:
            case Opcodes.IF_ICMPGT: case Opcodes.IF_ICMPLE:
            case Opcodes.IF_ACMPEQ: case Opcodes.IF_ACMPNE:
            case Opcodes.IFNULL: case Opcodes.IFNONNULL:
                return 3;
            case Opcodes.GOTO_W: case Opcodes.JSR_W:
                return 5;
            case Opcodes.TABLESWITCH: {
                int pad = (4 - ((offset + 1) & 3)) & 3;
                return 1 + pad + 12 + 4 * ((AbstractInsnNode.TableSwitchInsn) n).labels.size();
            }
            case Opcodes.LOOKUPSWITCH: {
                int pad = (4 - ((offset + 1) & 3)) & 3;
                return 1 + pad + 8 + 8 * ((AbstractInsnNode.LookupSwitchInsn) n).labels.size();
            }
            default:
                return 1;
        }
    }

    private void emitInsn(DataOut d, AbstractInsnNode n, Map<AbstractInsnNode, Integer> labelPos,
            Map<AbstractInsnNode, Integer> insnOffset) {
        int op = n.opcode;
        if (n instanceof AbstractInsnNode.Insn) {
            d.u1(op);
        } else if (n instanceof AbstractInsnNode.IntInsn) {
            AbstractInsnNode.IntInsn ii = (AbstractInsnNode.IntInsn) n;
            d.u1(op);
            if (op == Opcodes.BIPUSH || op == Opcodes.NEWARRAY) {
                d.u1(ii.operand & 0xFF);
            } else { // SIPUSH
                d.u2(ii.operand & 0xFFFF);
            }
        } else if (n instanceof AbstractInsnNode.VarInsn) {
            if (op == Opcodes.ILOAD_0 || op == Opcodes.ILOAD_1 || op == Opcodes.ILOAD_2
                    || op == Opcodes.ILOAD_3 || op == Opcodes.LLOAD_0 || op == Opcodes.LLOAD_1
                    || op == Opcodes.LLOAD_2 || op == Opcodes.LLOAD_3
                    || op == Opcodes.FLOAD_0 || op == Opcodes.FLOAD_1 || op == Opcodes.FLOAD_2
                    || op == Opcodes.FLOAD_3 || op == Opcodes.DLOAD_0 || op == Opcodes.DLOAD_1
                    || op == Opcodes.DLOAD_2 || op == Opcodes.DLOAD_3
                    || op == Opcodes.ALOAD_0 || op == Opcodes.ALOAD_1 || op == Opcodes.ALOAD_2
                    || op == Opcodes.ALOAD_3 || op == Opcodes.ISTORE_0 || op == Opcodes.ISTORE_1
                    || op == Opcodes.ISTORE_2 || op == Opcodes.ISTORE_3
                    || op == Opcodes.LSTORE_0 || op == Opcodes.LSTORE_1 || op == Opcodes.LSTORE_2
                    || op == Opcodes.LSTORE_3 || op == Opcodes.FSTORE_0 || op == Opcodes.FSTORE_1
                    || op == Opcodes.FSTORE_2 || op == Opcodes.FSTORE_3
                    || op == Opcodes.DSTORE_0 || op == Opcodes.DSTORE_1 || op == Opcodes.DSTORE_2
                    || op == Opcodes.DSTORE_3 || op == Opcodes.ASTORE_0 || op == Opcodes.ASTORE_1
                    || op == Opcodes.ASTORE_2 || op == Opcodes.ASTORE_3) {
                d.u1(op);
            } else {
                d.u1(op);
                d.u1(((AbstractInsnNode.VarInsn) n).var & 0xFF);
            }
        } else if (n instanceof AbstractInsnNode.TypeInsn) {
            d.u1(op);
            d.u2(pool.cls(((AbstractInsnNode.TypeInsn) n).desc));
        } else if (n instanceof AbstractInsnNode.FieldInsn) {
            AbstractInsnNode.FieldInsn f = (AbstractInsnNode.FieldInsn) n;
            d.u1(op);
            d.u2(pool.ref(9, f.owner, f.name, f.desc));
        } else if (n instanceof AbstractInsnNode.MethodInsn) {
            AbstractInsnNode.MethodInsn m = (AbstractInsnNode.MethodInsn) n;
            d.u1(op);
            d.u2(pool.ref(m.itf ? 11 : 10, m.owner, m.name, m.desc));
            if (op == Opcodes.INVOKEINTERFACE) {
                d.u1(argSlots(m.desc) + 1);
                d.u1(0);
            }
        } else if (n instanceof AbstractInsnNode.InvokeDynamicInsn) {
            AbstractInsnNode.InvokeDynamicInsn ind = (AbstractInsnNode.InvokeDynamicInsn) n;
            d.u1(Opcodes.INVOKEDYNAMIC);
            d.u2(pool.invokedynamic(ind.bsmIndex, ind.name, ind.desc));
            d.u1(0);
            d.u1(0);
        } else if (n instanceof AbstractInsnNode.LdcInsn) {
            Object c = ((AbstractInsnNode.LdcInsn) n).cst;
            boolean isLongOrDouble = c instanceof Long || c instanceof Double;
            if (isLongOrDouble) {
                d.u1(Opcodes.LDC2_W);
                d.u2(poolIdx(c));
            } else {
                int idx = poolIdx(c);
                if (idx <= 255) {
                    d.u1(Opcodes.LDC);
                    d.u1(idx);
                } else {
                    d.u1(Opcodes.LDC_W);
                    d.u2(idx);
                }
            }
        } else if (n instanceof AbstractInsnNode.IincInsn) {
            AbstractInsnNode.IincInsn i = (AbstractInsnNode.IincInsn) n;
            if (iincWide(i)) {
                d.u1(Opcodes.WIDE);
                d.u1(Opcodes.IINC);
                d.u2(i.var & 0xFFFF);
                d.u2(i.incr & 0xFFFF);
            } else {
                d.u1(Opcodes.IINC);
                d.u1(i.var & 0xFF);
                d.u1(i.incr & 0xFF);
            }
        } else if (n instanceof AbstractInsnNode.MultiANewArrayInsn) {
            AbstractInsnNode.MultiANewArrayInsn m = (AbstractInsnNode.MultiANewArrayInsn) n;
            d.u1(Opcodes.MULTIANEWARRAY);
            d.u2(pool.cls(m.desc));
            d.u1(m.dims);
        } else if (n instanceof AbstractInsnNode.JumpInsn) {
            AbstractInsnNode.JumpInsn j = (AbstractInsnNode.JumpInsn) n;
            int opAbs = insnOffset.get(n).intValue();
            int target = pos(j.target, labelPos) - opAbs;
            if (op == Opcodes.GOTO_W || op == Opcodes.JSR_W) {
                d.u1(op);
                d.u4(target);
            } else {
                d.u1(op);
                d.u2(target);
            }
        } else if (n instanceof AbstractInsnNode.TableSwitchInsn) {
            AbstractInsnNode.TableSwitchInsn t = (AbstractInsnNode.TableSwitchInsn) n;
            int opAbs = insnOffset.get(n).intValue();
            d.u1(Opcodes.TABLESWITCH);
            int pad = (4 - (d.b.size() & 3)) & 3;
            for (int i = 0; i < pad; i++) {
                d.u1(0);
            }
            d.u4(pos(t.dflt, labelPos) - opAbs);
            d.u4(t.min);
            d.u4(t.max);
            for (AbstractInsnNode l : t.labels) {
                d.u4(pos(l, labelPos) - opAbs);
            }
        } else if (n instanceof AbstractInsnNode.LookupSwitchInsn) {
            AbstractInsnNode.LookupSwitchInsn t = (AbstractInsnNode.LookupSwitchInsn) n;
            int opAbs = insnOffset.get(n).intValue();
            d.u1(Opcodes.LOOKUPSWITCH);
            int pad = (4 - (d.b.size() & 3)) & 3;
            for (int i = 0; i < pad; i++) {
                d.u1(0);
            }
            d.u4(pos(t.dflt, labelPos) - opAbs);
            d.u4(t.labels.size());
            for (int i = 0; i < t.labels.size(); i++) {
                d.u4(t.keys.get(i).intValue());
                d.u4(pos(t.labels.get(i), labelPos) - opAbs);
            }
        } else {
            throw new IllegalStateException("cannot emit " + n.getClass().getSimpleName());
        }
    }

    /** Number of stack slots consumed by a method descriptor's parameters. */
    private static int argSlots(String desc) {
        int i = desc.indexOf('(');
        int end = desc.indexOf(')', i);
        int slots = 0;
        for (int j = i + 1; j < end; j++) {
            char c = desc.charAt(j);
            if (c == 'J' || c == 'D') {
                slots += 2;
            } else if (c == 'L') {
                while (desc.charAt(j) != ';') {
                    j++;
                }
                slots++;
            } else if (c == '[') {
                while (desc.charAt(j) == '[') {
                    j++;
                }
                if (desc.charAt(j) == 'L') {
                    while (desc.charAt(j) != ';') {
                        j++;
                    }
                }
                slots++;
            } else {
                slots++;
            }
        }
        return slots;
    }

    private int poolIdx(Object c) {        if (c instanceof Integer || c instanceof Float || c instanceof Long
                || c instanceof Double) {
            return pool.number(c);
        }
        if (c instanceof String) {
            return pool.str((String) c);
        }
        if (c instanceof com.fullasm.classfile.ClassParser.HandleValue) {
            com.fullasm.classfile.ClassParser.HandleValue h =
                    (com.fullasm.classfile.ClassParser.HandleValue) c;
            int tag = h.kind <= 4 ? 9 : (h.kind == 9 ? 11 : 10);
            return pool.methodHandle(h.kind, pool.ref(tag, h.owner, h.name, h.desc));
        }
        if (c instanceof com.fullasm.classfile.ClassParser.ClassValue) {
            return pool.cls(((com.fullasm.classfile.ClassParser.ClassValue) c).name);
        }
        if (c instanceof com.fullasm.classfile.ClassParser.MethodTypeValue) {
            return pool.methodType(((com.fullasm.classfile.ClassParser.MethodTypeValue) c).desc);
        }
        throw new IllegalStateException("cannot ldc constant " + c);
    }

    private byte[] lineNumberTable(ClassNode.MethodNode m, Map<AbstractInsnNode, Integer> labelPos) {
        if (m.lineTable.isEmpty()) {
            return null;
        }
        java.io.ByteArrayOutputStream ab = new java.io.ByteArrayOutputStream();
        DataOut ad = new DataOut(ab);
        ad.u2(m.lineTable.size());
        for (Object[] lt : m.lineTable) {
            ad.u2(pos((AbstractInsnNode) lt[0], labelPos));
            ad.u2(((Integer) lt[1]).intValue());
        }
        return ab.toByteArray();
    }

    private byte[] localVarTable(ClassNode.MethodNode m, Map<AbstractInsnNode, Integer> labelPos) {
        if (m.localVars.isEmpty()) {
            return null;
        }
        java.io.ByteArrayOutputStream ab = new java.io.ByteArrayOutputStream();
        DataOut ad = new DataOut(ab);
        ad.u2(m.localVars.size());
        for (Object[] lv : m.localVars) {
            int s = pos((AbstractInsnNode) lv[0], labelPos);
            int e = pos((AbstractInsnNode) lv[1], labelPos);
            ad.u2(s);
            ad.u2(e - s);
            ad.u2(pool.utf8((String) lv[2]));
            ad.u2(pool.utf8((String) lv[3]));
            ad.u2(((Integer) lv[4]).intValue());
        }
        return ab.toByteArray();
    }

    private byte[] localVarTypeTable(ClassNode.MethodNode m, Map<AbstractInsnNode, Integer> labelPos) {
        if (m.localVarTypes.isEmpty()) {
            return null;
        }
        java.io.ByteArrayOutputStream ab = new java.io.ByteArrayOutputStream();
        DataOut ad = new DataOut(ab);
        ad.u2(m.localVarTypes.size());
        for (Object[] lv : m.localVarTypes) {
            int s = pos((AbstractInsnNode) lv[0], labelPos);
            int e = pos((AbstractInsnNode) lv[1], labelPos);
            ad.u2(s);
            ad.u2(e - s);
            ad.u2(pool.utf8((String) lv[2]));
            ad.u2(pool.utf8((String) lv[3]));
            ad.u2(((Integer) lv[4]).intValue());
        }
        return ab.toByteArray();
    }

    /** Write a StackMapTable from structured frames, using the smallest frame form. */
    private byte[] stackMapTable(ClassNode cn, ClassNode.MethodNode m,
                                 Map<AbstractInsnNode, Integer> labelPos) {
        if (m.frames == null) {
            return null;
        }
        java.io.ByteArrayOutputStream ab = new java.io.ByteArrayOutputStream();
        DataOut ad = new DataOut(ab);
        ad.u2(m.frames.size());
        int prevOffset = -1;
        // The JVM derives append/chop/same frames from the method's initial
        // locals, so the first frame's "previous" locals are those.
        List<String> prevLocals = ClassParser.methodLocals(cn, m);
        for (Object[] fr : m.frames) {
            int offset = pos((AbstractInsnNode) fr[0], labelPos);
            int delta = offset - prevOffset - 1;
            prevOffset = offset;
            @SuppressWarnings("unchecked")
            List<String> curLocals = (List<String>) fr[1];
            @SuppressWarnings("unchecked")
            List<String> stack = (List<String>) fr[2];
            if (stack.isEmpty()) {
                if (curLocals.equals(prevLocals)) {
                    if (delta <= 63) {
                        ad.u1(delta);
                    } else {
                        ad.u1(251);
                        ad.u2(delta);
                    }
                } else if (curLocals.size() < prevLocals.size()
                        && !prevLocals.isEmpty()
                        && prevLocals.subList(0, curLocals.size()).equals(curLocals)) {
                    int k = prevLocals.size() - curLocals.size();
                    if (k <= 3) {
                        ad.u1(251 - k);
                        ad.u2(delta);
                    } else {
                        fullFrame(ad, delta, curLocals, stack);
                    }
                } else if (curLocals.size() > prevLocals.size()
                        && !prevLocals.isEmpty()
                        && curLocals.subList(0, prevLocals.size()).equals(prevLocals)) {
                    int k = curLocals.size() - prevLocals.size();
                    if (k <= 3) {
                        ad.u1(251 + k);
                        ad.u2(delta);
                        for (int j = prevLocals.size(); j < curLocals.size(); j++) {
                            writeVerification(ad, curLocals.get(j));
                        }
                    } else {
                        fullFrame(ad, delta, curLocals, stack);
                    }
                } else {
                    fullFrame(ad, delta, curLocals, stack);
                }
            } else if (stack.size() == 1 && curLocals.equals(prevLocals) && delta <= 63) {
                ad.u1(64 + delta);
                writeVerification(ad, stack.get(0));
            } else if (stack.size() == 1 && curLocals.equals(prevLocals)) {
                ad.u1(247);
                ad.u2(delta);
                writeVerification(ad, stack.get(0));
            } else {
                fullFrame(ad, delta, curLocals, stack);
            }
            prevLocals = curLocals;
        }
        return ab.toByteArray();
    }

    private void fullFrame(DataOut ad, int delta, List<String> locals, List<String> stack) {
        ad.u1(255);
        ad.u2(delta);
        ad.u2(locals.size());
        for (String v : locals) {
            writeVerification(ad, v);
        }
        ad.u2(stack.size());
        for (String v : stack) {
            writeVerification(ad, v);
        }
    }

    private void writeVerification(DataOut ad, String v) {
        if (v.equals("T")) {
            ad.u1(0);
        } else if (v.equals("I")) {
            ad.u1(1);
        } else if (v.equals("F")) {
            ad.u1(2);
        } else if (v.equals("D")) {
            ad.u1(3);
        } else if (v.equals("J")) {
            ad.u1(4);
        } else if (v.equals("N")) {
            ad.u1(5);
        } else if (v.equals("U")) {
            ad.u1(6);
        } else if (v.startsWith("L")) {
            ad.u1(7);
            ad.u2(pool.cls(v.substring(1)));
        } else if (v.startsWith("U@")) {
            ad.u1(8);
            ad.u2(Integer.parseInt(v.substring(2)));
        } else {
            throw new IllegalStateException("bad verification type " + v);
        }
    }

    // ---- modified UTF-8 ----

    static byte[] encodeMutf8(String s) {
        int len = 0;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c >= 0x0001 && c <= 0x007F) {
                len++;
            } else if (c <= 0x07FF) {
                len += 2;
            } else {
                len += 3;
            }
        }
        byte[] out = new byte[len];
        int p = 0;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c >= 0x0001 && c <= 0x007F) {
                out[p++] = (byte) c;
            } else if (c <= 0x07FF) {
                out[p++] = (byte) (0xC0 | (c >> 6));
                out[p++] = (byte) (0x80 | (c & 0x3F));
            } else {
                out[p++] = (byte) (0xE0 | (c >> 12));
                out[p++] = (byte) (0x80 | ((c >> 6) & 0x3F));
                out[p++] = (byte) (0x80 | (c & 0x3F));
            }
        }
        return out;
    }

    // ---- little data out ----

    private static final class DataOut {
        private final java.io.ByteArrayOutputStream b;

        DataOut(java.io.ByteArrayOutputStream b) {
            this.b = b;
        }

        void u1(int v) {
            b.write(v & 0xFF);
        }

        void u2(int v) {
            b.write((v >> 8) & 0xFF);
            b.write(v & 0xFF);
        }

        void u4(int v) {
            b.write((v >> 24) & 0xFF);
            b.write((v >> 16) & 0xFF);
            b.write((v >> 8) & 0xFF);
            b.write(v & 0xFF);
        }

        void bytes(byte[] a) {
            b.write(a, 0, a.length);
        }
    }
}
