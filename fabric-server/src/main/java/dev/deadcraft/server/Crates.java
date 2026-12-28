package dev.deadcraft.server;

import com.mojang.math.Transformation;
import dev.deadcraft.server.match.Layout.Place;
import dev.deadcraft.server.match.Match;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Barrels to break with a bullet or a fist: a few souls, now and then some health. They only look like blocks; one can walk through them. */
final class Crates {
	static final int BACK = MapLife.minutes(3), SOULS = 15;
	/** How often there's health in it, and how much, as a share of all of theirs. */
	private static final double HEALTH_IN = 0.2, HEALTH = 0.08;
	private static final double SIZE = 0.9, THERE = 56, GONE = 64;

	private static final class Box extends Display.BlockDisplay {
		final Crates all;
		final Crate crate;

		Box(ServerLevel level, Crates all, Crate crate) {
			super(EntityTypes.BLOCK_DISPLAY, level);
			this.all = all;
			this.crate = crate;
			setBlockState(Blocks.BARREL.defaultBlockState().setValue(net.minecraft.world.level.block.BarrelBlock.FACING, net.minecraft.core.Direction.UP));
			setTransformation(new Transformation(new Vector3f((float) -SIZE / 2, 0, (float) -SIZE / 2), new Quaternionf(), new Vector3f((float) SIZE), new Quaternionf()));
			// To be found in the night.
			setBrightnessOverride(new net.minecraft.util.Brightness(9, 9));
			setPos(crate.at);
			setYRot(crate.yaw);
		}

		/** Minecraft's own have no size, so nothing would hit them. */
		@Override
		protected AABB makeBoundingBox(Vec3 at) {
			return new AABB(at.x - SIZE / 2, at.y, at.z - SIZE / 2, at.x + SIZE / 2, at.y + SIZE, at.z + SIZE / 2);
		}

		@Override
		public boolean shouldBeSaved() {
			return false;
		}
	}

	private static final class Crate {
		final Vec3 at;
		final float yaw;
		Box box;
		int back;

		Crate(Vec3 at, float yaw) {
			this.at = at;
			this.yaw = yaw;
		}
	}

	private final MapLife life;
	private final List<Crate> crates = new ArrayList<>();

	Crates(MapLife life, List<Place> places) {
		this.life = life;
		places.forEach(this::add);
	}

	void add(Place p) {
		crates.add(new Crate(life.at(p), p.yaw()));
	}

	void tick() {
		// A tenth of them each tick.
		for (int i = life.now % 10; i < crates.size(); i += 10) {
			var c = crates.get(i);
			if (c.box != null && c.box.isRemoved()) c.box = null;
			boolean there = life.now >= c.back && life.near(c.at, c.box == null ? THERE : GONE);
			if (there && c.box == null) c.box = life.add(new Box(life.level, this, c));
			else if (!there && c.box != null) {
				c.box.discard();
				c.box = null;
			}
		}
	}

	static boolean is(Entity e) {
		return e instanceof Box;
	}

	/** By a bullet or a fist of theirs. */
	static void hit(ServerPlayer by, Entity box) {
		var b = (Box) box;
		if (!b.isRemoved() && b.all.life.heroes.contains(by)) b.all.broken(by, b.crate);
	}

	private void broken(ServerPlayer by, Crate c) {
		c.box.discard();
		c.box = null;
		c.back = life.now + BACK;
		var at = c.at.add(0, SIZE / 2, 0);
		life.level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.BARREL.defaultBlockState()), at.x, at.y, at.z, 24, 0.25, 0.25, 0.25, 0.05);
		life.level.playSound(null, at.x, at.y, at.z, SoundEvents.WOOD_BREAK, SoundSource.BLOCKS, 1, 0.9f);
		Combat.souls(by, SOULS);
		if (life.random.nextDouble() >= HEALTH_IN) return;
		Combat.heal(by, Combat.most(by) * HEALTH);
		life.level.sendParticles(ParticleTypes.HEART, at.x, at.y + 0.4, at.z, 3, 0.2, 0.2, 0.2, 0);
	}

	/** For tests: where those standing now are. */
	List<Vec3> standing() {
		return crates.stream().filter(c -> c.box != null && !c.box.isRemoved()).map(c -> c.at).toList();
	}
}
