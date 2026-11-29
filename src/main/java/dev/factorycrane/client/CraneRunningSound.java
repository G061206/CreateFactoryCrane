package dev.factorycrane.client;

import java.lang.ref.WeakReference;
import java.util.Map;
import java.util.WeakHashMap;

import com.simibubi.create.AllSoundEvents;
import dev.factorycrane.CraneControllerEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;

public final class CraneRunningSound extends AbstractTickableSoundInstance {
    private static final Map<CraneControllerEntity, CraneRunningSound> ACTIVE = new WeakHashMap<>();
    private final WeakReference<CraneControllerEntity> source;
    private final boolean winch;

    private CraneRunningSound(CraneControllerEntity crane) {
        super((crane.isHoisting() ? AllSoundEvents.COGS : AllSoundEvents.TRAIN3).getMainEvent(),
            SoundSource.BLOCKS, SoundInstance.createUnseededRandom());
        source = new WeakReference<>(crane);
        winch = crane.isHoisting();
        looping = true;
        volume = .01f;
        tick();
    }

    public static void update(CraneControllerEntity crane) {
        if (crane.travelRate() <= 0) return;
        var client = Minecraft.getInstance();
        var hook = crane.visualPosition(0);
        if (client.getCameraEntity() == null || client.getCameraEntity().distanceToSqr(
            hook.x + .5, crane.getBlockPos().getY() - .5, hook.z + .5) > 16 * 16) return;
        var manager = client.getSoundManager();
        var current = ACTIVE.get(crane);
        if (current != null && !current.isStopped() && current.winch == crane.isHoisting()) {
            if (crane.getLevel().getGameTime() % 20 != 0 || manager.isActive(current)) return;
        }
        if (current != null) current.stop();
        var sound = new CraneRunningSound(crane);
        ACTIVE.put(crane, sound);
        manager.play(sound);
    }

    @Override
    public void tick() {
        var crane = source.get();
        var client = Minecraft.getInstance();
        if (crane == null || crane.isRemoved() || client.level == null || crane.getLevel() != client.level) {
            stop();
            return;
        }
        var hook = crane.visualPosition(0);
        if (hook == null) {
            stop();
            return;
        }
        x = hook.x + .5;
        y = crane.getBlockPos().getY() - .5;
        z = hook.z + .5;
        float rate = crane.travelRate();
        if (rate <= 0 || winch != crane.isHoisting() || client.getCameraEntity() == null
            || client.getCameraEntity().distanceToSqr(x, y, z) > 18 * 18) {
            volume *= .45f;
            if (volume < .01f) stop();
            return;
        }
        float speed = Mth.sqrt(rate);
        volume = Mth.lerp(.4f, volume, .13f + .32f * speed);
        pitch = (winch ? .85f : .65f) + .65f * speed;
    }
}
