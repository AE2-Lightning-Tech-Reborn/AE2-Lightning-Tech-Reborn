package com.moakiee.ae2lt.test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.commons.ClassRemapper;
import org.objectweb.asm.commons.SimpleRemapper;

/** Runs a concrete injection fixture while its Minecraft dependencies use the native FML loader. */
public final class UntransformedMixinFixture {
    private UntransformedMixinFixture() {}

    public static byte[] bytecode(String name) throws IOException {
        return Files.readAllBytes(Path.of(System.getProperty("ae2lt.test.mainClasses"))
                .resolve(name.replace('.', '/') + ".class"));
    }

    public static byte[] remap(byte[] bytes, Map<String, String> names) {
        var internalNames = new java.util.HashMap<String, String>();
        names.forEach((from, to) -> internalNames.put(from.replace('.', '/'), to.replace('.', '/')));
        var writer = new ClassWriter(0);
        new ClassReader(bytes).accept(new ClassRemapper(writer, new SimpleRemapper(internalNames)), 0);
        return writer.toByteArray();
    }

    public static Object create(String name) throws ReflectiveOperationException {
        var parent = UntransformedMixinFixture.class.getClassLoader();
        var fixtureName = "com.moakiee.ae2lt.test.fixtures." + name.substring(name.lastIndexOf('.') + 1);
        var loader = new ClassLoader(parent) {
            @Override protected Class<?> loadClass(String requested, boolean resolve) throws ClassNotFoundException {
                if (!fixtureName.equals(requested)) return super.loadClass(requested, resolve);
                var loaded = findLoadedClass(requested);
                if (loaded == null) {
                    try {
                        var writer = new ClassWriter(0);
                        new ClassReader(bytecode(name)).accept(new ClassVisitor(Opcodes.ASM9, writer) {
                            @Override public void visit(int version, int access, String type, String signature,
                                    String superclass, String[] interfaces) {
                                super.visit(version, access & ~Opcodes.ACC_ABSTRACT, type, signature, superclass, interfaces);
                            }
                        }, 0);
                        var bytes = remap(writer.toByteArray(), Map.of(name, fixtureName));
                        loaded = defineClass(requested, bytes, 0, bytes.length);
                    } catch (IOException exception) {
                        throw new ClassNotFoundException(requested, exception);
                    }
                }
                if (resolve) resolveClass(loaded);
                return loaded;
            }
        };
        var constructor = loader.loadClass(fixtureName).getDeclaredConstructor();
        constructor.setAccessible(true);
        return constructor.newInstance();
    }
}
