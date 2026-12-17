package thaumicenergistics.mixins;

import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.nio.file.Files;
import java.util.List;
import java.util.Set;
import net.neoforged.fml.loading.LoadingModList;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

/** 在目标类加载前排除缺席的可选模组，不依赖尚未创建的 ModList。 */
public final class ThEOptionalMixinPlugin implements IMixinConfigPlugin {
    @Override public void onLoad(String mixinPackage) { }
    @Override public String getRefMapperConfig() { return null; }
    @Override public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        if (mixinClassName.contains(".compat.aae.")) {
            return loaded("advanced_ae") && (mixinClassName.endsWith("Essentia") || !loaded("appflux"));
        }
        if (mixinClassName.contains(".compat.eae.")) return loaded("extendedae")
                && hasMethod("extendedae", targetClassName, "findExternalStorages", "(Ljava/util/Map;)V");
        if (!mixinClassName.contains(".eap.")) return true;
        return loaded("extendedae_plus");
    }

    /**
     * Any ExtendedAE version is allowed: without this method only this one extra is missing, the game must start.
     * Read from the mod's file, because its classes cannot be loaded yet.
     */
    private static boolean hasMethod(String modId, String className, String name, String descriptor) {
        boolean[] found = {false};
        var file = LoadingModList.get().getModFileById(modId).getFile();
        try (var bytes = Files.newInputStream(file.findResource(className.replace('.', '/') + ".class"))) {
            new ClassReader(bytes).accept(new ClassVisitor(Opcodes.ASM9) {
                @Override
                public MethodVisitor visitMethod(int access, String method, String desc, String signature, String[] errors) {
                    found[0] |= method.equals(name) && desc.equals(descriptor);
                    return null;
                }
            }, ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        } catch (IOException missing) {
            // As if the method were missing.
        }
        if (!found[0]) {
            LogUtils.getLogger().warn("{} has no {}{}: its essentia support is off", className, name, descriptor);
        }
        return found[0];
    }

    private static boolean loaded(String id) {
        var mods = LoadingModList.get();
        return mods != null && mods.getMods().stream()
                .anyMatch(mod -> mod.getModId().equals(id));
    }
    @Override public void acceptTargets(Set<String> mine, Set<String> others) { }
    @Override public List<String> getMixins() { return null; }
    @Override public void preApply(String target, ClassNode node, String mixin, IMixinInfo info) { }
    @Override public void postApply(String target, ClassNode node, String mixin, IMixinInfo info) { }
}
