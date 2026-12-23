/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.integration.display;

import org.cloudburstmc.math.imaginary.Quaternionf;
import org.cloudburstmc.math.vector.Vector3f;
import org.geysermc.geyser.entity.spawn.EntitySpawnContext;
import org.geysermc.geyser.entity.type.Entity;
import org.geysermc.geyser.translator.item.ItemTranslator;
import org.geysermc.mcprotocollib.protocol.data.game.item.ItemStack;
import org.geysermc.mcprotocollib.protocol.data.game.entity.type.EntityType;

/**
 * One Java item or block display, owned by Geyser's normal per-session entity lifecycle.
 *
 * <p>Java metadata only records what the display should look like; {@link #flush} sends the difference to the
 * Bedrock client, under the session's {@link DisplayFlushQueue} (a crowd of model bones must not keep Geyser's
 * session thread busy for longer than a tick).
 */
final class TwilightItemDisplay extends Entity implements DisplayFlushQueue.Target {
    private static final float[] IDENTITY_CONTEXT = {0, 0, 0, 0, 0, 0, 1, 1, 1};
    /** Revisions are {@code sequence * 2 + 1} with a new pose, {@code sequence * 2} with only new timing. */
    private static final int SEQUENCES = 500_000;
    /** Longest interpolation a stretched update may get (see {@link DisplayFlushQueue#MAX_LAG}). */
    private static final float TICK_SECONDS = 0.05f;

    private final GeyserDisplayBridge bridge;
    private final DisplayFlushQueue.Slot slot = new DisplayFlushQueue.Slot(this);
    /** The pose Java sent, the same pose normalised, and the pose the client was told (the entity's property defaults at first). */
    private final float[] pending = DisplayPose.identity().values();
    private final float[] target = new float[DisplayPose.SIZE];
    private final float[] wire = new float[DisplayWire.SIZE];
    private final float[] sentTo = DisplayWire.IDENTITY.clone();
    private final DisplayTiming timing = new DisplayTiming();
    private final DisplayAppearance appearance = new DisplayAppearance();
    private final float[] sentContext = IDENTITY_CONTEXT.clone();
    private float[] contexts;
    private Integer durationTicks, delayTicks;
    private int sequence;
    private boolean poseDirty, timingDirty, dirty;
    private int billboard, light = -1, tint;
    private int sentAppearance = -9, sentStyle, sentTint;
    private float sentSeconds, sentDelay;

    TwilightItemDisplay(EntitySpawnContext spawn, GeyserDisplayBridge bridge) {
        super(spawn);
        this.bridge = bridge;
        // Java displays have one entity rotation, not an independent living head.
        // A zero head yaw makes Bedrock turn mounted meshes toward that heading.
        setHeadYaw(getYaw());
    }

    @Override public void moveRelativeRaw(double x, double y, double z, float yaw, float pitch,
                                          float headYaw, boolean onGround) {
        if (actor.withheld()) moveAbsoluteRaw(getPosition().add(x, y, z), yaw, pitch, yaw, onGround, false);
        else super.moveRelativeRaw(x, y, z, yaw, pitch, yaw, onGround);
    }

    @Override public void moveAbsoluteRaw(Vector3f position, float yaw, float pitch, float headYaw,
                                          boolean onGround, boolean teleported) {
        if (actor.withheld()) {
            setPosition(position);
            setYaw(yaw);
            setPitch(pitch);
            setHeadYaw(yaw);
            setOnGround(onGround);
        } else {
            super.moveAbsoluteRaw(position, yaw, pitch, yaw, onGround, teleported);
        }
    }

    @Override public void updateHeadLookRotation(float headYaw) {
        // A display has no independently rotatable head.
    }

    @Override public void setRiderSeatPosition(Vector3f position) {
        Entity vehicle = getVehicle();
        if (vehicle != null && vehicle.getEntityType() == EntityType.AREA_EFFECT_CLOUD) {
            // Java clouds attach passengers at their full height; displays attach
            // at their feet. Geyser's generic 75% mount offset places a display
            // 0.125 blocks too low, potentially sampling light inside the floor.
            position = Vector3f.from(position.getX(), vehicle.getJavaDefinition().height(), position.getZ());
        } else if (vehicle instanceof org.geysermc.geyser.entity.type.LivingEntity) {
            Vector3f seat = JavaSeats.of(vehicle.getEntityType().name(), vehicle.getBoundingBoxHeight(), vehicle.getJavaDefinition().height());
            if (seat != null) position = seat;
        }
        super.setRiderSeatPosition(position);
    }

    void delay(int ticks) { delayTicks = Math.clamp(ticks, -72_000, 72_000); timingDirty = true; dirty = true; }
    void duration(int ticks) { durationTicks = Math.clamp(ticks, 0, 72_000); timingDirty = true; dirty = true; }
    void vector(int offset, Vector3f value) {
        pending[offset] = value.getX(); pending[offset + 1] = value.getY(); pending[offset + 2] = value.getZ(); poseDirty = true; dirty = true;
    }
    void rotation(int offset, Quaternionf value) {
        pending[offset] = value.getX(); pending[offset + 1] = value.getY(); pending[offset + 2] = value.getZ(); pending[offset + 3] = value.getW(); poseDirty = true; dirty = true;
    }
    void context(byte value) { appearance.context(value); dirty = true; }
    void viewRange(float value) { appearance.viewRange(value); dirty = true; }

    /** Java's billboard constraint: 0 fixed, 1 vertical, 2 horizontal, 3 center. */
    void billboard(byte value) {
        billboard = value >= 0 && value <= 3 ? value : 0;
        dirty = true;
    }

    /** Java's brightness override ({@code block << 4 | sky << 20}), or -1 for the light at the display. */
    void brightness(int packed) {
        light = packed < 0 ? -1 : ((packed >> 4) & 15) * 16 + ((packed >> 20) & 15);
        dirty = true;
    }

    /** The style property: billboard (2 bits), dropped item (1 bit) and the light override + 1 (block * 16 + sky). */
    static int style(int billboard, boolean dropped, int light) {
        return billboard | (dropped ? 4 : 0) | (light + 1) << 3;
    }

    private String modelScope;
    private final DisplayActor actor = new DisplayActor();

    @Override public void spawnEntity() {
        modelScope = bridge.track(this);
        actor.initialize(bridge.variants(session).isEmpty() || bridge.suppresses(this, modelScope));
        if (actor.withheld()) {
            setValid(true);
            bridge.displayWithheld();
        } else {
            super.spawnEntity();
        }
    }

    @Override public void despawnEntity() {
        bridge.forget(this);
        if (actor.withheld()) setValid(false);
        else super.despawnEntity();
    }

    boolean exposedToBedrock(boolean tracksHitbox) {
        // Velocity can establish the backend after its first spawn packets. A verified
        // cached hitbox establishes the scope for those displays whose spawn had no scope.
        return actor.exposed(current(), modelScope != null, tracksHitbox);
    }

    boolean current() {
        return isValid() && bridge.sameScope(this, modelScope)
                && session.getEntityCache().getEntityByJavaId(javaId()) == this;
    }

    boolean prune() {
        if (current() || modelScope == null && isValid() && session.getEntityCache().getEntityByJavaId(javaId()) == this) return false;
        if (isValid() && session.getEntityCache().getEntityByJavaId(javaId()) == this) {
            actor.reconcile(true, true, geyserId(), session::sendUpstreamPacket, () -> {});
        }
        return true;
    }

    /** Changes only the Bedrock actor. The Java display keeps its identity, metadata and mount graph. */
    void recheck() {
        actor.reconcile(current(), bridge.variants(session).isEmpty() || bridge.suppresses(this, modelScope), geyserId(), packet -> {
            session.sendUpstreamPacket(packet);
            bridge.displayRemoved();
        }, () -> {
            poseDirty = true;
            flush(0, true);
            super.spawnEntity();
        });
    }

    @Override public void addAdditionalSpawnData(org.cloudburstmc.protocol.bedrock.packet.AddEntityPacket packet) {
        super.addAdditionalSpawnData(packet);
        Entity vehicle = getVehicle();
        if (vehicle == null || !vehicle.isValid()) return;
        int seat = vehicle.getPassengers().indexOf(this);
        if (seat < 0) return;
        var type = seat == 0 ? org.cloudburstmc.protocol.bedrock.data.entity.EntityLinkData.Type.RIDER
                : org.cloudburstmc.protocol.bedrock.data.entity.EntityLinkData.Type.PASSENGER;
        packet.getEntityLinks().add(new org.cloudburstmc.protocol.bedrock.data.entity.EntityLinkData(
                vehicle.geyserId(), geyserId(), type, false, false, 0f));
    }

    void item(ItemStack stack) {
        DisplayIndex.Variant selected = null;
        tint = 0;
        if (stack != null && stack.getAmount() > 0) {
            tint = DisplayTint.encode(DisplayItems.tint(stack));
            if (!bridge.modelBones() && DisplayItems.modelBone(DisplayItems.itemModel(stack))) {
                // Another extension (GeyserModelEngine) draws this model: its bones stay invisible here.
                show(null);
                return;
            }
            selected = select(bridge, session, stack, false);
            if (selected == null) bridge.unshown(session, unshownKeys(stack, false));
            String model = DisplayItems.itemModel(stack);
            int rgb = DisplayItems.dyedColor(stack);
            if (selected != null && model != null && rgb >= 0 && !DisplayItems.modelBone(model)) {
                DisplayIndex.Variant dyed = DisplayDyeVariant.find(bridge.variants(session), model, rgb);
                if (dyed != null) {
                    selected = dyed;
                    tint = 0;
                } else {
                    bridge.unshown(session, java.util.List.of(DisplayKeys.dyed(DisplayKeys.model(model), rgb)));
                }
            }
        }
        show(selected);
    }

    /** A block display's block state (Java's block state id). */
    void block(int state) {
        DisplayIndex.Variant selected = null;
        String key = blockKey(state);
        tint = 0;
        if (key != null) {
            selected = bridge.variants(session).blocks().get(key);
            if (selected == null) bridge.unshown(session, java.util.List.of(key));
        }
        show(selected);
    }

    private void show(DisplayIndex.Variant selected) {
        appearance.variant(selected == null ? -1 : selected.ordinal());
        contexts = selected == null ? null : selected.contexts();
        dirty = true;
    }

    /** The key of a block state, or null for air and states Geyser does not know. */
    static String blockKey(int state) {
        try {
            var blockState = org.geysermc.geyser.level.block.type.BlockState.of(state);
            String text = blockState.toString();
            if (text.equals("minecraft:air") || text.equals("minecraft:cave_air") || text.equals("minecraft:void_air")) return null;
            String key = DisplayKeys.block(text);
            return DisplayKeys.valid(key) ? key : null;
        } catch (RuntimeException | LinkageError unknown) {
            return null;
        }
    }

    /**
     * The variant Java's model of a stack corresponds to: a model bone by its item model, a custom item by the
     * Bedrock item Geyser maps it to, otherwise the item's own model. With {@code customOnly} (dropped items, which
     * Bedrock draws itself) only custom items Java draws in 3D qualify.
     */
    static DisplayIndex.Variant select(GeyserDisplayBridge bridge, org.geysermc.geyser.session.GeyserSession session,
                                       ItemStack stack, boolean customOnly) {
        DisplayIndex index = bridge.variants(session);
        if (index.isEmpty()) return null;
        // Model bones have no Bedrock item: their item_model names them.
        String model = DisplayItems.itemModel(stack);
        DisplayIndex.Variant selected = model == null ? null : index.models().get(model);
        if (selected == null && model != null && !index.models().isEmpty()) {
            // One item model for every bone (BetterModel 3.3): the bone is the custom model data.
            for (String key : DisplayItems.boneKeys(stack)) {
                selected = index.models().get(key);
                if (selected != null) break;
            }
        }
        if (selected == null && !index.items().isEmpty()) {
            var item = ItemTranslator.translateToBedrock(session, stack);
            selected = index.items().get(item.getDefinition().getIdentifier());
        }
        if (customOnly) return selected == null || index.flat().contains(selected.ordinal()) ? null : selected;
        if (selected == null && model == null) {
            // A player head draws its skin; its variant is keyed by the skin.
            String skin = DisplayItems.skin(stack);
            if (skin != null) return index.heads().get(skin);
        }
        if (selected == null && model == null) {
            String base = DisplayItems.baseItem(stack.getId());
            if (base != null) selected = index.vanilla().get(base);
        }
        return selected;
    }

    /** What to report for a stack the pack cannot show: its custom keys, else its own item. */
    static java.util.List<String> unshownKeys(ItemStack stack, boolean customOnly) {
        java.util.List<String> keys = DisplayItems.keys(stack);
        if (customOnly || !keys.isEmpty()) return keys;
        String skin = DisplayItems.itemModel(stack) == null ? DisplayItems.skin(stack) : null;
        if (skin != null) {
            keys.add(DisplayKeys.head(skin));
            return keys;
        }
        String base = DisplayItems.baseItem(stack.getId());
        if (base != null && DisplayItems.itemModel(stack) == null) {
            String key = DisplayKeys.item(base);
            if (DisplayKeys.valid(key)) keys.add(key);
        }
        return keys;
    }

    @Override public void updateBedrockMetadata() {
        if (actor.withheld()) return;
        if (dirty) request();
        super.updateBedrockMetadata();
    }

    /** Hands the pending state to the session's queue, which flushes it now or within a few ticks. */
    private void request() {
        dirty = false;
        if (bridge.revision == null || bridge.appearance == null) return;
        var player = session.getPlayerEntity();
        double distance = Double.MAX_VALUE;
        if (player != null) {
            Vector3f at = getPosition(), from = player.getPosition();
            float dx = at.getX() - from.getX(), dy = at.getY() - from.getY(), dz = at.getZ() - from.getZ();
            distance = (double) dx * dx + (double) dy * dy + (double) dz * dz;
        }
        bridge.queue(session).mark(slot, distance);
    }

    @Override public boolean alive() { return current(); }

    /**
     * Sends what differs from what the client has: the item and its display transform together, the style and tint,
     * and the target pose with its timing. {@code lagTicks} above one means this display was held back (far away or
     * over the tick's budget): its interpolation then lasts at least that long, so the motion stays continuous.
     */
    @Override public boolean flush(int lagTicks) {
        return !actor.withheld() && !bridge.variants(session).isEmpty() && flush(lagTicks, false);
    }

    private boolean flush(int lagTicks, boolean respawn) {
        long now = System.nanoTime();
        boolean posed = false, poseChanged = false;
        if (poseDirty) {
            posed = DisplayPose.normalize(pending, target);
            if (posed) {
                DisplayWire.encode(target, sentTo, wire);
                for (int i = 0; i < DisplayWire.SIZE; i++) {
                    if (wire[i] != sentTo[i]) {
                        poseChanged = true;
                        break;
                    }
                }
            }
        }
        if (timingDirty) {
            timing.update(durationTicks, delayTicks, now);
        }
        float seconds = timing.seconds(), delay = timing.delay(now);
        boolean sendTiming = poseChanged || timingDirty || respawn;
        if (poseChanged && lagTicks > 1 && seconds > 0) {
            seconds = Math.min(3600f, Math.max(seconds, lagTicks * TICK_SECONDS));
            delay = Math.max(delay, 0f);
        }
        poseDirty = false;
        timingDirty = false;
        durationTicks = null;
        delayTicks = null;

        float[] source = contexts == null ? IDENTITY_CONTEXT : contexts;
        int offset = contexts == null ? 0 : appearance.context() * 9;
        boolean contextChanged = false;
        for (int i = 0; i < 9; i++) {
            if (source[offset + i] != sentContext[i]) {
                contextChanged = true;
                break;
            }
        }
        int packed = appearance.packed(), style = style(billboard, false, light);
        boolean appearanceChanged = packed != sentAppearance, styleChanged = style != sentStyle, tintChanged = tint != sentTint;
        if (!appearanceChanged && !contextChanged && !styleChanged && !tintChanged && !sendTiming) return false;

        boolean newPose = respawn || posed && poseChanged;
        boolean newContext = contextChanged || respawn;
        float[] outgoingPose = posed ? wire : sentTo;
        float newSeconds = seconds, newDelay = delay;
        int revision = 0;
        if (sendTiming) {
            sequence = (sequence + 1) % SEQUENCES;
            revision = DisplayActor.revision(sequence, newPose);
        }
        int newRevision = revision;
        // The transform and the item change together, so the client never shows one with the other's values.
        updatePropertiesBatched(batch -> {
            if (respawn || appearanceChanged) batch.update(bridge.appearance, packed);
            if (newContext) for (int i = 0; i < 9; i++) batch.update(bridge.context[i], source[offset + i]);
            if ((respawn || styleChanged) && bridge.style != null) batch.update(bridge.style, style);
            if ((respawn || tintChanged) && bridge.tint != null) batch.update(bridge.tint, tint);
            if (sendTiming) {
                if (newPose) for (int i = 0; i < DisplayWire.SIZE; i++) if (respawn || wire[i] != sentTo[i]) batch.update(bridge.to[i], outgoingPose[i]);
                if (respawn || newSeconds != sentSeconds) batch.update(bridge.seconds, newSeconds);
                if (respawn || newDelay != sentDelay) batch.update(bridge.delay, newDelay);
                batch.update(bridge.revision, newRevision);
            }
        }, false);
        if (contextChanged) System.arraycopy(source, offset, sentContext, 0, 9);
        if (poseChanged) System.arraycopy(wire, 0, sentTo, 0, DisplayWire.SIZE);
        if (sendTiming) {
            sentSeconds = seconds;
            sentDelay = delay;
        }
        dirty = false;
        sentAppearance = packed;
        sentStyle = style;
        sentTint = tint;
        return true;
    }
}

/** Looks up a baked dye colour without requiring a display session. */
final class DisplayDyeVariant {
    private DisplayDyeVariant() { }

    /** Finds the baked colour variant for an item model, if the pack contains it. */
    static DisplayIndex.Variant find(DisplayIndex index, String model, int rgb) {
        return index.models().get(DisplayKeys.dyed(model, rgb));
    }
}
