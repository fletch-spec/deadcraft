package dev.deadcraft.client;

import com.mojang.blaze3d.audio.SoundBuffer;
import dev.deadcraft.client.hero.HeroAnimator;
import dev.deadcraft.client.hero.HeroRenderer;
import dev.deadcraft.fight.Fighter;
import dev.deadcraft.move.HeroMove;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.zip.ZipFile;
import javax.sound.sampled.AudioFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractSoundInstance;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.Sound;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.client.sounds.WeighedSoundEvents;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.util.valueproviders.ConstantFloat;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.phys.Vec3;

/**
 * The sounds of moving, from the player's own Deadlock ({@code tools/hero-export}, SoundPack.cs: {@code movement.dcsounds} and
 * {@code <hero>.dcsounds}), through Minecraft's sound engine and its Players slider. Jumps, dashes and slides sound as they happen;
 * steps and cloth when the hero's clips say.
 */
public final class MoveSounds {
	private static final String SHARED = "movement";
	private static final int RATE = 44100;
	/** Deadlock's 0 dB, as Minecraft's volume. By ear against Minecraft's own sounds; a guess. */
	private static final float LOUD = 0.35f;
	/** What a hero's shoe finds under it is this much quieter than the shoe, dB. A guess: how Deadlock mixes them isn't in the files read. */
	private static final float GROUND = -12, HARD_GROUND = -18;
	/** A fifth quieter than Deadlock's file has them, as asked for after playing (2026-12-28), dB. */
	private static final float STEPS = -1.94f;
	/** Crouched, one's own steps (Deadlock's file), dB. */
	private static final float CROUCHED = -6;
	/** In the air this long, coming down is a landing. */
	private static final double LANDING_S = 0.2;
	/** A slide is as loud as it is fast, between these speeds (Deadlock's file), units a second. */
	private static final double SLIDE_QUIET = 150, SLIDE_LOUD = 500;

	record Layer(float decibels, float pitch, float from, float to, float chance, int[] clips) {}

	record Cue(float at, String event) {}

	/** One file of sounds. */
	record Pack(String name, Map<String, List<Layer>> events, Map<String, List<Cue>> cues, byte[][] clips) {
		static Pack read(String name, Path file) throws IOException {
			var events = new HashMap<String, List<Layer>>();
			var cues = new HashMap<String, List<Cue>>();
			try (var zip = new ZipFile(file.toFile())) {
				String[] lines;
				try (var in = zip.getInputStream(zip.getEntry("manifest.txt"))) {
					lines = new String(in.readAllBytes(), StandardCharsets.UTF_8).split("\n");
				}
				if (!lines[0].trim().matches("version [123]")) throw new IOException(file + " is from another version of Deadcraft (" + lines[0].trim() + ")");
				for (String line : lines) {
					String[] w = line.trim().split(" ");
					if (w[0].equals("event")) {
						int[] of = java.util.Arrays.stream(w[7].split(",")).mapToInt(Integer::parseInt).toArray();
						events.computeIfAbsent(w[1], k -> new ArrayList<>()).add(new Layer(Float.parseFloat(w[2]), Float.parseFloat(w[3]), Float.parseFloat(w[4]), Float.parseFloat(w[5]), Float.parseFloat(w[6]), of));
					} else if (w[0].equals("cue")) cues.computeIfAbsent(w[1], k -> new ArrayList<>()).add(new Cue(Float.parseFloat(w[2]), w[3]));
				}
				byte[][] clips = new byte[zip.size() - 1][];
				for (int i = 0; i < clips.length; i++) try (var in = zip.getInputStream(zip.getEntry(i + ".pcm"))) {
					clips[i] = in.readAllBytes();
				}
				return new Pack(name, events, cues, clips);
			}
		}
	}

	/** By name; empty where this computer has no such file. */
	private static final Map<String, CompletableFuture<java.util.Optional<Pack>>> packs = new ConcurrentHashMap<>();
	/** How often each sound has been played for the player themselves, and for others; for the log and the scripted run. */
	static final Map<String, Integer> played = new TreeMap<>(), heard = new TreeMap<>();
	private static final RandomSource random = SoundInstance.createUnseededRandom();

	/** The player's own: always as near, and from the middle. */
	static final MoveSounds MINE = new MoveSounds();
	/** How far off others are heard, blocks. A guess. */
	private static final int HEARD = 28;
	/** Someone who isn't drawn has no clip to go by: a step each so many blocks. */
	private static final double STRIDE = 1.9;

	/** Whose: the hero's name, what its clips play (null if it isn't drawn), and where it is (null for the player's own). */
	private String hero = "";
	private HeroAnimator.Playing playing;
	private volatile Vec3 at;

	private Slide slide;
	private double airTime, sinceStep;
	private boolean climbing;
	private int entry = -1;
	private String clip = "";
	private float phase;

	MoveSounds() {}

	void of(String hero, HeroAnimator.Playing playing, Vec3 at) {
		this.hero = hero == null ? "" : hero;
		this.playing = playing;
		this.at = at;
	}

	private static Pack pack(String name) {
		return packs.computeIfAbsent(name, n -> CompletableFuture.supplyAsync(() -> {
			Path file = HeroRenderer.heroFile(n + ".dcsounds");
			try {
				if (Files.exists(file)) return java.util.Optional.of(Pack.read(n, file));
			} catch (IOException | RuntimeException e) {
				Follow.LOG.warn("Deadcraft: can't read {}", file, e);
			}
			return java.util.Optional.empty();
		})).getNow(java.util.Optional.empty()).orElse(null);
	}

	/** Whether this computer has Deadlock's sounds for everyone, and for this hero. */
	static boolean shared() {
		return pack(SHARED) != null;
	}

	boolean own() {
		return playing != null && pack(hero) != null;
	}

	/** Every frame: what happened in it ({@link dev.deadcraft.move.HeroMove}'s bits) and how the hero moves now, Deadlock's units. */
	void frame(int happened, HeroMove.Mode mode, boolean grounded, boolean crouched, double speed, SoundType ground, double dt) {
		boolean quietly = crouched && mode == HeroMove.Mode.MOVE;
		if (shared()) {
			if ((happened & HeroMove.DASH_JUMPED) != 0) play(SHARED, "dash_jump", 0);
			else if ((happened & HeroMove.JUMPED) != 0) play(SHARED, "jump", 0);
			if ((happened & HeroMove.AIR_JUMPED) != 0) play(SHARED, "air_jump", 0);
			if ((happened & HeroMove.WALL_JUMPED) != 0) play(SHARED, "wall_jump", 0);
			if ((happened & HeroMove.DASHED) != 0) play(SHARED, "dash", 0);
			if ((happened & HeroMove.AIR_DASHED) != 0) play(SHARED, "air_dash", 0);
			slides(happened, mode, grounded, speed);
		} else {
			// Without Deadlock's: Minecraft's nearest.
			if ((happened & (HeroMove.DASHED | HeroMove.AIR_DASHED)) != 0) minecraft(SoundEvents.BREEZE_SLIDE, 0.5f, 1.5f);
			if ((happened & (HeroMove.AIR_JUMPED | HeroMove.WALL_JUMPED | HeroMove.DASH_JUMPED)) != 0) minecraft(SoundEvents.BREEZE_JUMP, 0.5f, 1.3f);
		}
		boolean landed = (happened & HeroMove.LANDED) != 0;
		if (own()) {
			if (landed) {
				if (climbing) step(quietly, ground, "footstep");
				else if (airTime > LANDING_S) step(quietly, ground, "jumpland");
			}
			cues(quietly, ground);
		} else {
			entry = -1;
			sinceStep += grounded && mode == HeroMove.Mode.MOVE ? speed / 64 * dt : 0;
			if (sinceStep > STRIDE || landed && airTime > LANDING_S) {
				sinceStep = 0;
				if (pack(hero) != null) step(quietly, ground, landed ? "jumpland" : "footstep");
				else if (ground != null) minecraft(ground.getStepSound(), ground.getVolume() * 0.12f, ground.getPitch());
			}
		}
		airTime = grounded ? 0 : airTime + dt;
		climbing = mode == HeroMove.Mode.CLIMB;
	}

	/** What someone did with their hands: {@link dev.deadcraft.fight.Fighter}'s bits. {@code first}: after a while without shooting. */
	void fight(int happened, boolean first, boolean grounded) {
		if ((happened & Fighter.FIRED) != 0 && !any(first ? "fire_first" : "fire", "fire")) minecraft(SoundEvents.CROSSBOW_SHOOT, 0.5f, 1.6f);
		if ((happened & Fighter.RELOADS) != 0 && !any("reload")) minecraft(SoundEvents.CROSSBOW_LOADING_START.value(), 0.6f, 1.2f);
		if ((happened & Fighter.RELOADED) != 0 && !any("reload_end")) minecraft(SoundEvents.CROSSBOW_LOADING_END.value(), 0.6f, 1.2f);
		if ((happened & Fighter.SWUNG) != 0 && !any("swing")) minecraft(SoundEvents.PLAYER_ATTACK_SWEEP, 0.4f, 1.2f);
		if ((happened & Fighter.LUNGED) != 0) {
			if (!any("swing_heavy")) minecraft(SoundEvents.PLAYER_ATTACK_SWEEP, 0.6f, 0.8f);
			shared(grounded ? "melee_dash" : "melee_air_dash");
		}
		if ((happened & Fighter.PARRIES) != 0 && !shared("parry")) minecraft(SoundEvents.ARMOR_EQUIP_IRON.value(), 0.6f, 1.4f);
	}

	/** The first of these the hero has. */
	private boolean any(String... events) {
		var own = pack(hero);
		if (own != null) for (String e : events) if (own.events.containsKey(e)) {
			play(hero, e, 0);
			return true;
		}
		return false;
	}

	/** One that all heroes have alike. */
	boolean shared(String event) {
		if (!shared() || !pack(SHARED).events.containsKey(event)) return false;
		play(SHARED, event, 0);
		return true;
	}

	/** One of a hero's abilities', by Deadlock's name for it, there, or the player's own (null). */
	static void ability(String hero, String event, Vec3 at) {
		var one = at == null ? MINE : new MoveSounds();
		if (at != null) one.at = at;
		if (pack(hero) != null) one.play(hero, event, 0);
	}

	/** The same, over and over. {@code at}: where it is, every tick; null for the player's own. */
	static void loop(String hero, String event, java.util.function.Supplier<Vec3> at, java.util.function.BooleanSupplier over) {
		var from = pack(hero);
		var layers = from == null ? null : from.events.get(event);
		if (layers == null) return;
		var one = at == null ? MINE : new MoveSounds();
		if (at != null) one.at = at.get();
		for (var l : layers) {
			var sound = new Slide(one, id(hero, l.clips[0]), l.pitch, gain(l.decibels)) {
				@Override
				public void tick() {
					if (at != null) one.at = at.get();
					ends = over.getAsBoolean();
					super.tick();
				}
			};
			sound.share = 1;
			Minecraft.getInstance().getSoundManager().play(sound);
		}
		one.count(event);
	}

	private void minecraft(SoundEvent sound, float volume, float pitch) {
		var mc = Minecraft.getInstance();
		var from = at;
		volume *= MoveSettings.SOUND.share();
		if (from != null) mc.level.playLocalSound(from.x, from.y, from.z, sound, SoundSource.PLAYERS, volume, pitch, false);
		else if (mc.player != null) mc.player.playSound(sound, volume, pitch);
	}

	private void slides(int happened, HeroMove.Mode mode, boolean grounded, double speed) {
		boolean sliding = mode == HeroMove.Mode.SLIDE;
		if ((happened & HeroMove.SLID) != 0) play(SHARED, "slide_start", 0);
		if (sliding && slide == null) {
			var layer = pack(SHARED).events.get("slide_loop").getFirst();
			slide = new Slide(this, id(SHARED, layer.clips[0]), layer.pitch, gain(layer.decibels));
			Minecraft.getInstance().getSoundManager().play(slide);
			count("slide_loop");
		} else if (!sliding && slide != null) {
			slide.ends = true;
			slide = null;
			if (grounded) play(SHARED, "slide_stop", 0);
		}
		if (slide != null) slide.share = (float) Math.clamp((speed - SLIDE_QUIET) / (SLIDE_LOUD - SLIDE_QUIET), 0, 1);
	}

	/** The sounds the hero's clip has reached since the last frame. */
	private void cues(boolean quietly, SoundType ground) {
		var now = playing;
		float from = now.entry() == entry && (now.loops() || now.clip().equals(clip)) ? phase : now.loops() ? now.phase() : -1;
		for (var cue : pack(hero).cues.getOrDefault(now.clip(), List.of()))
			if (passed(from, now.phase(), cue.at, now.loops())) step(quietly, ground, cue.event);
		entry = now.entry();
		clip = now.clip();
		phase = now.phase();
	}

	static boolean passed(float from, float to, float at, boolean loops) {
		return loops && to < from ? at > from || at <= to : at > from && at <= to;
	}

	/** A sound of the hero's own, with the ground's if it's a foot coming down. */
	private void step(boolean quietly, SoundType ground, String event) {
		float quieter = quietly ? CROUCHED : 0;
		if (event.equals("footstep")) quieter += STEPS;
		play(hero, event, quieter);
		if (ground == null || !shared() || !event.equals("footstep") && !event.equals("jumpland")) return;
		String kind = kind(ground);
		play(SHARED, "ground_" + kind, quieter + (kind.equals("wood") || kind.equals("metal") || kind.equals("glass") ? HARD_GROUND : GROUND));
	}

	private static String kind(SoundType g) {
		if (g == SoundType.WOOD || g == SoundType.CHERRY_WOOD || g == SoundType.BAMBOO_WOOD || g == SoundType.NETHER_WOOD || g == SoundType.LADDER || g == SoundType.SCAFFOLDING) return "wood";
		if (g == SoundType.METAL || g == SoundType.COPPER || g == SoundType.NETHERITE_BLOCK || g == SoundType.CHAIN || g == SoundType.ANVIL || g == SoundType.IRON) return "metal";
		if (g == SoundType.SNOW || g == SoundType.POWDER_SNOW || g == SoundType.WOOL) return "snow";
		if (g == SoundType.GLASS) return "glass";
		if (g == SoundType.GRASS || g == SoundType.GRAVEL || g == SoundType.SAND || g == SoundType.ROOTED_DIRT || g == SoundType.MOSS || g == SoundType.MUD || g == SoundType.CROP) return "dirt";
		return "concrete";
	}

	private void count(String event) {
		(at == null ? played : heard).merge(event, 1, Integer::sum);
	}

	private void play(String pack, String event, float decibels) {
		var from = pack(pack);
		if (from == null) return;
		for (Layer l : from.events.getOrDefault(event, List.of())) {
			if (random.nextFloat() >= l.chance) continue;
			Minecraft.getInstance().getSoundManager().play(new Once(at, id(pack, l.clips[random.nextInt(l.clips.length)]), l.pitch + l.from + (l.to - l.from) * random.nextFloat(), gain(l.decibels + decibels)));
		}
		count(event);
	}

	private static float gain(float decibels) {
		return LOUD * MoveSettings.SOUND.share() * (float) Math.pow(10, decibels / 20);
	}

	void stop() {
		if (slide != null) slide.ends = true;
		slide = null;
		airTime = 0;
		entry = -1;
	}

	// ---- into Minecraft's sound engine -------------------------------------------------------

	private static Identifier id(String pack, int clip) {
		return Identifier.fromNamespaceAndPath("deadcraft", "move/" + pack + "/" + clip);
	}

	/** One of these, asked for by Minecraft's sound engine as a file of its own ({@code sounds/move/<pack>/<clip>.ogg}); null if it isn't. */
	public static CompletableFuture<SoundBuffer> buffer(Identifier file) {
		String[] path = file.getPath().split("/");
		if (!file.getNamespace().equals("deadcraft") || path.length != 4 || !path[1].equals("move")) return null;
		byte[] samples = pack(path[2]).clips[Integer.parseInt(path[3].replace(".ogg", ""))];
		var data = ByteBuffer.allocateDirect(samples.length).order(ByteOrder.nativeOrder()).put(samples).flip();
		return CompletableFuture.completedFuture(new SoundBuffer(data, new AudioFormat(RATE, 16, 1, true, false)));
	}

	private static Sound sound(Identifier id) {
		return new Sound(id, ConstantFloat.of(1), ConstantFloat.of(1), 1, Sound.Type.FILE, false, false, HEARD);
	}

	private static final class Once extends AbstractSoundInstance {
		Once(Vec3 at, Identifier id, float pitch, float volume) {
			super(id, SoundSource.PLAYERS, SoundInstance.createUnseededRandom());
			this.pitch = pitch;
			this.volume = volume;
			relative = at == null;
			attenuation = relative ? Attenuation.NONE : Attenuation.LINEAR;
			if (relative) return;
			x = at.x;
			y = at.y;
			z = at.z;
		}

		@Override
		public WeighedSoundEvents getOrResolve(SoundManager manager) {
			sound = sound(identifier);
			return soundEvent = new WeighedSoundEvents(identifier, null);
		}
	}

	private static class Slide extends AbstractTickableSoundInstance {
		/** Fades out over this many ticks (Deadlock's half a second). */
		private static final float FADE = 10;
		private final MoveSounds of;
		private final float loudest;
		volatile float share;
		volatile boolean ends;

		Slide(MoveSounds of, Identifier id, float pitch, float volume) {
			super(SoundEvent.createVariableRangeEvent(id), SoundSource.PLAYERS, SoundInstance.createUnseededRandom());
			this.pitch = pitch;
			loudest = volume;
			this.volume = 0;
			looping = true;
			this.of = of;
			relative = of.at == null;
			attenuation = relative ? Attenuation.NONE : Attenuation.LINEAR;
			follow();
		}

		private void follow() {
			var at = of.at;
			if (relative || at == null) return;
			x = at.x;
			y = at.y;
			z = at.z;
		}

		@Override
		public boolean canStartSilent() {
			return true;
		}

		@Override
		public void tick() {
			follow();
			if (!ends) volume += (loudest * share - volume) * 0.5f;
			else if ((volume -= loudest / FADE) <= 0) stop();
		}

		@Override
		public WeighedSoundEvents getOrResolve(SoundManager manager) {
			sound = sound(identifier);
			return soundEvent = new WeighedSoundEvents(identifier, null);
		}
	}
}
