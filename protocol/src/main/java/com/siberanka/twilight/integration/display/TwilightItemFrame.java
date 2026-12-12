/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.integration.display;

import org.cloudburstmc.math.vector.Vector2f;
import org.cloudburstmc.math.vector.Vector3f;
import org.cloudburstmc.math.vector.Vector3i;
import org.cloudburstmc.protocol.bedrock.data.entity.EntityDataTypes;
import org.cloudburstmc.protocol.bedrock.packet.AddEntityPacket;
import org.cloudburstmc.protocol.bedrock.packet.RemoveEntityPacket;
import org.cloudburstmc.protocol.bedrock.packet.UpdateBlockPacket;
import org.geysermc.geyser.entity.spawn.EntitySpawnContext;
import org.geysermc.geyser.entity.type.ItemFrameEntity;
import org.geysermc.mcprotocollib.protocol.data.game.entity.metadata.EntityMetadata;
import org.geysermc.geyser.util.InteractionResult;
import org.geysermc.mcprotocollib.protocol.data.game.entity.metadata.MetadataType;
import org.geysermc.mcprotocollib.protocol.data.game.entity.metadata.type.IntEntityMetadata;
import org.geysermc.mcprotocollib.protocol.data.game.entity.metadata.type.ObjectEntityMetadata;
import org.geysermc.mcprotocollib.protocol.data.game.entity.player.Hand;
import org.geysermc.mcprotocollib.protocol.data.game.entity.object.Direction;
import org.geysermc.mcprotocollib.protocol.data.game.item.ItemStack;

/**
 * A Java item frame. Bedrock has item frames only as blocks, always drawn with their frame and an item icon, while
 * Java draws an invisible frame's item alone with its model: ItemsAdder and other furniture plugins build furniture
 * from invisible frames, which on Bedrock lay as frames on the floor showing a small picture. An invisible frame
 * whose item the pack has a display model for is shown as that model in Java's pose instead; other items stay
 * Geyser's frame block. With {@code geyser.visible-frame-models} on, a visible frame's custom 3D item is shown the same
 * way (Bedrock would draw it turned and resized inside its own frame): the empty Bedrock frame block stays and takes
 * the clicks, and Java moves a visible frame's item 0.4375 out instead of 0.5.
 *
 * <p>Java's ItemFrameRenderer draws the item at the frame's centre: it moves by the facing direction times 0.46875,
 * turns the frame to face that way, moves half a block out of an invisible frame, turns by the frame's rotation in
 * eighths of a turn, halves the size and draws the item's {@code fixed} display context. The display entity draws
 * an item display's transformation followed by a half turn (Java's ItemDisplayRenderer), so that half turn is undone
 * on the right.
 *
 * <p>Geyser turns a Java frame entity by the facing's yaw (and pitch for up and down) in every move it sends, but
 * the pose above is already relative to an unturned entity. A turned display put the model back to front inside the
 * wall (north, yaw 180: never drawn) or sideways (east, west, up, down), so the entity is kept unturned.
 */
final class TwilightItemFrame extends ItemFrameEntity {
    private static final int FIXED = 8;

    private final GeyserDisplayBridge bridge;
    private ItemStack stack;
    private Direction facing = Direction.SOUTH;
    private int turns;
    private boolean invisible, shown, frameRemoved;
    /** A visible frame shown as a display model; Geyser's own copy of its item is then empty. */
    boolean visibleModel;
    private EntityMetadata<ItemStack, ?> lastMetadata;
    private int sequence;
    private DisplayIndex.Variant model;

    TwilightItemFrame(EntitySpawnContext spawn, GeyserDisplayBridge bridge) {
        super(spawn);
        this.bridge = bridge;
    }

    @Override public void setDirection(Direction direction) {
        super.setDirection(direction);
        if (direction != null) facing = direction;
    }

    @Override public void setItemInFrame(EntityMetadata<ItemStack, ?> metadata) {
        lastMetadata = metadata;
        stack = metadata.getValue();
        // A visible frame shown as a model gets an empty frame block, so Bedrock draws no turned item inside it.
        super.setItemInFrame(!invisible && choose() != null ? emptied(metadata) : metadata);
        // Geyser may send the frame block again while updating its contained item.
        if (invisible) frameRemoved = false;
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static EntityMetadata<ItemStack, ?> emptied(EntityMetadata<ItemStack, ?> metadata) {
        return new ObjectEntityMetadata<ItemStack>(metadata.getId(), (MetadataType<ItemStack>) (MetadataType) metadata.getType(), null);
    }

    @Override public void setItemRotation(IntEntityMetadata metadata) {
        super.setItemRotation(metadata);
        turns = Math.floorMod(metadata.getPrimitiveValue(), 8);
        if (invisible) frameRemoved = false;
    }

    @Override protected void setInvisible(boolean value) {
        super.setInvisible(value);
        invisible = value;
    }

    @Override public void spawnEntity() {
        refresh(true);
        if (!shown || visibleModel) super.spawnEntity();
        valid = true;
    }

    @Override public void updateBedrockMetadata() {
        refresh(false);
        if (!shown || visibleModel) super.updateBedrockMetadata();
    }

    @Override public ItemStack getHeldItem() {
        return visibleModel ? stack : super.getHeldItem();
    }

    @Override public InteractionResult interact(Hand hand) {
        if (!visibleModel) return super.interact(hand);
        // Geyser's rule, applied to the real item: its own copy is empty so the frame block draws nothing.
        boolean empty = stack == null || stack.getAmount() <= 0;
        return empty && session.getPlayerInventory().getItemInHand(hand).isEmpty() ? InteractionResult.PASS : InteractionResult.SUCCESS;
    }

    @Override public void moveRelativeRaw(double x, double y, double z, float yaw, float pitch, float headYaw, boolean onGround) {
        super.moveRelativeRaw(x, y, z, 0, 0, 0, onGround);
    }

    @Override public void moveAbsoluteRaw(Vector3f target, float yaw, float pitch, float headYaw, boolean onGround, boolean teleported) {
        super.moveAbsoluteRaw(target, 0, 0, 0, onGround, teleported);
    }

    @Override public void teleport(Vector3f target, float yaw, float pitch, boolean onGround) {
        super.teleport(target, 0, 0, onGround);
    }

    @Override public void updatePositionAndRotation(double x, double y, double z, float yaw, float pitch, boolean onGround) {
        super.updatePositionAndRotation(x, y, z, 0, 0, onGround);
    }

    @Override public void updateRotation(float yaw, float pitch, boolean onGround) {
        super.updateRotation(0, 0, onGround);
    }

    @Override public void updateHeadLookRotation(float headYaw) {
        super.updateHeadLookRotation(0);
    }

    @Override public void despawnEntity() {
        hideModel();
        super.despawnEntity();
    }

    /** Chooses between Geyser's frame block and the display model, and sends what changed. */
    private void refresh(boolean spawning) {
        DisplayIndex.Variant chosen = choose();
        if (chosen == null) {
            if (shown || frameRemoved || visibleModel) {
                hideModel();
                frameRemoved = false;
                // Give Geyser the real item back so the frame block draws it again.
                if (visibleModel && lastMetadata != null) super.setItemInFrame(lastMetadata);
                visibleModel = false;
                updateBlock(true);
            }
            model = null;
            return;
        }
        boolean visibleChosen = !invisible;
        if (visibleChosen != visibleModel) {
            // The frame changed between visible and invisible: the actor's box and Geyser's item differ.
            hideModel();
            if (visibleChosen && lastMetadata != null) super.setItemInFrame(emptied(lastMetadata));
            if (!visibleChosen && lastMetadata != null) super.setItemInFrame(lastMetadata);
            if (visibleChosen && !spawning) {
                frameRemoved = false;
                updateBlock(true);
            }
            visibleModel = visibleChosen;
        }
        if (!visibleChosen && !frameRemoved) removeFrameBlock();
        if (shown && model != null && model.ordinal() == chosen.ordinal() && !spawning) {
            sendPose(chosen);
            return;
        }
        hideModel();
        model = chosen;
        sendPose(chosen);
        showModel();
    }

    /** The display variant for this frame's item, or null for Geyser's frame block. Visible frames need the switch. */
    private DisplayIndex.Variant choose() {
        if (stack == null || stack.getAmount() <= 0 || bridge.appearance == null) return null;
        // The frame block displays map contents rather than the map item icon.
        if ("minecraft:filled_map".equals(DisplayItems.baseItem(stack.getId()))) return null;
        if (!invisible) return bridge.visibleFrameModels() ? TwilightItemDisplay.select(bridge, session, stack, false) : null;
        DisplayIndex.Variant chosen = TwilightItemDisplay.select(bridge, session, stack, false);
        if (chosen == null) bridge.unshown(session, TwilightItemDisplay.unshownKeys(stack, false));
        return chosen;
    }

    private void sendPose(DisplayIndex.Variant variant) {
        float[] pose = pose(facing, turns, invisible);
        float[] contexts = variant.contexts();
        int appearance = variant.ordinal() * 9 + FIXED;
        // A shown actor needs the update at once: Geyser's dirty flush ends in ItemFrameEntity.updateBedrockMetadata,
        // which only updates the block. Before showModel the batch rides in the AddEntityPacket.
        updatePropertiesBatched(batch -> {
            batch.update(bridge.appearance, appearance);
            if (bridge.style != null) batch.update(bridge.style, TwilightItemDisplay.style(0, false, -1));
            for (int i = 0; i < 9; i++) {
                batch.update(bridge.context[i], contexts == null ? (i >= 6 ? 1f : 0f) : contexts[FIXED * 9 + i]);
            }
            if (bridge.revision != null) {
                float[] wire = new float[DisplayWire.SIZE];
                DisplayWire.encode(pose, null, wire);
                for (int i = 0; i < DisplayWire.SIZE; i++) batch.update(bridge.to[i], wire[i]);
                batch.update(bridge.seconds, 0f);
                batch.update(bridge.delay, 0f);
                // A new revision makes the client take the pose at once (no interpolation: seconds 0).
                sequence = (sequence + 1) % 500_000;
                batch.update(bridge.revision, sequence * 2 + 1);
            }
        }, shown);
    }

    private void showModel() {
        AddEntityPacket packet = new AddEntityPacket();
        packet.setIdentifier(bedrockDefinition.identifier().toString());
        packet.setRuntimeEntityId(geyserId);
        packet.setUniqueEntityId(geyserId);
        packet.setPosition(position);
        packet.setMotion(Vector3f.ZERO);
        packet.setRotation(Vector2f.ZERO);
        packet.setHeadRotation(0);
        packet.setBodyRotation(0);
        // The frame's own box, so Bedrock players can still hit and use the furniture.
        boolean flat = facing == Direction.UP || facing == Direction.DOWN;
        // Bedrock derives the blob shadow from the ordinary bounding box.
        // Keep the actor visible, but use an independent custom interaction box.
        if (visibleModel) {
            // The frame block takes the clicks and no blob shadow is wanted.
            packet.getMetadata().put(EntityDataTypes.WIDTH, 0.01f);
            packet.getMetadata().put(EntityDataTypes.HEIGHT, 0.01f);
        } else if (bridge.frameShadowHitbox()) {
            packet.getMetadata().put(EntityDataTypes.WIDTH, 0.01f);
            packet.getMetadata().put(EntityDataTypes.HEIGHT, 0.01f);
            packet.getMetadata().put(EntityDataTypes.HITBOX, FrameHitbox.metadata(flat));
        } else {
            packet.getMetadata().put(EntityDataTypes.WIDTH, 0.75f);
            packet.getMetadata().put(EntityDataTypes.HEIGHT, flat ? 0.0625f : 0.75f);
        }
        if (propertyManager != null) {
            propertyManager.applyIntProperties(packet.getProperties().getIntProperties());
            propertyManager.applyFloatProperties(packet.getProperties().getFloatProperties());
        }
        session.sendUpstreamPacket(packet);
        shown = true;
    }

    private void hideModel() {
        if (!shown) return;
        RemoveEntityPacket packet = new RemoveEntityPacket();
        packet.setUniqueEntityId(geyserId);
        session.sendUpstreamPacket(packet);
        shown = false;
    }

    private void removeFrameBlock() {
        Vector3i block = position.toInt();
        UpdateBlockPacket packet = new UpdateBlockPacket();
        packet.setDataLayer(0);
        packet.setBlockPosition(block);
        packet.setDefinition(session.getBlockMappings().getBedrockAir());
        packet.getFlags().add(UpdateBlockPacket.Flag.PRIORITY);
        packet.getFlags().add(UpdateBlockPacket.Flag.NETWORK);
        packet.getFlags().add(UpdateBlockPacket.Flag.NEIGHBORS);
        session.sendUpstreamPacket(packet);
        frameRemoved = true;
    }

    static float[] pose(Direction facing, int turns) {
        return FramePose.pose(step(facing), yRot(facing), turns);
    }

    static float[] pose(Direction facing, int turns, boolean invisible) {
        return FramePose.pose(step(facing), yRot(facing), turns, invisible);
    }

    private static int[] step(Direction direction) {
        return switch (direction) {
            case DOWN -> new int[]{0, -1, 0};
            case UP -> new int[]{0, 1, 0};
            case NORTH -> new int[]{0, 0, -1};
            case SOUTH -> new int[]{0, 0, 1};
            case WEST -> new int[]{-1, 0, 0};
            case EAST -> new int[]{1, 0, 0};
        };
    }

    private static float yRot(Direction direction) {
        return switch (direction) {
            case WEST -> 90;
            case NORTH -> 180;
            case EAST -> 270;
            default -> 0;
        };
    }

}
