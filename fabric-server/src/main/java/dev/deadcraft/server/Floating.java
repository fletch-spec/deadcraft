package dev.deadcraft.server;

import com.mojang.math.Transformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Brightness;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** An item to be seen, turned to whoever looks and bright in any dark. Nobody can pick it up or hit it, and it's never saved. */
final class Floating extends Display.ItemDisplay {
	/** {@code up}: its middle above where it is, blocks. */
	Floating(ServerLevel level, Vec3 at, ItemStack stack, double size, double up) {
		super(EntityTypes.ITEM_DISPLAY, level);
		setItemStack(stack);
		setBillboardConstraints(BillboardConstraints.VERTICAL);
		setBrightnessOverride(Brightness.FULL_BRIGHT);
		setTransformation(new Transformation(new Vector3f(0, (float) up, 0), new Quaternionf(), new Vector3f((float) size), new Quaternionf()));
		setPos(at);
	}

	@Override
	public boolean shouldBeSaved() {
		return false;
	}

	/** Nor with the player who carries it. */
	@Override
	public boolean saveAsPassenger(net.minecraft.world.level.storage.ValueOutput out) {
		return false;
	}
}
