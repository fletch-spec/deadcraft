package dev.deadcraft.net;

import dev.deadcraft.fight.Press;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * What the Deadcraft client and server mods say to each other. Compiled into both jars; with both in one game (a
 * world opened to friends) only one copy is loaded, so registering twice is harmless.
 */
public final class Payloads {
	/** Goes up whenever a message changes: both sides must have the same. */
	public static final int VERSION = 7;
	private static final int MAX_PLAYERS = 200, MAX_NAME = 32, MAX_PROPS = 1000, MAX_TEXT = 200;
	/** Machines and statues with ids from here on are in the lobby, to try. */
	public static final int PRACTICE = 1000;
	/** A world whose folder has a file of this name was made for matches. */
	public static final String MATCH_WORLD = "deadcraft-match-world";
	private static boolean registered;

	private Payloads() {}

	public static synchronized void register() {
		if (registered) return;
		registered = true;
		PayloadTypeRegistry.serverboundPlay().register(Hello.TYPE, Hello.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Pick.TYPE, Pick.CODEC);
		PayloadTypeRegistry.serverboundPlay().registerLarge(Feedback.TYPE, Feedback.CODEC, Feedback.MAX_PICTURE + 20_000);
		PayloadTypeRegistry.serverboundPlay().register(Moving.TYPE, Moving.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Steps.TYPE, Steps.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(Steer.TYPE, Steer.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(Put.TYPE, Put.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(Seen.TYPE, Seen.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(Vitals.TYPE, Vitals.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(Struck.TYPE, Struck.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(Harmed.TYPE, Harmed.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(Show.TYPE, Show.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(Gone.TYPE, Gone.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(Marks.TYPE, Marks.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(Table.TYPE, Table.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(Todo.TYPE, Todo.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(Ground.TYPE, Ground.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(Fog.TYPE, Fog.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(Heroes.TYPE, Heroes.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(Props.TYPE, Props.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(Offer.TYPE, Offer.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(Hurry.TYPE, Hurry.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(Picked.TYPE, Picked.CODEC);
	}

	/** Client to server on joining: which version it has, and how many of the match's heroes it has files for. */
	public record Hello(int version, int heroes) implements CustomPacketPayload {
		public static final Type<Hello> TYPE = new Type<>(Identifier.fromNamespaceAndPath("deadcraft", "hello"));
		static final StreamCodec<RegistryFriendlyByteBuf, Hello> CODEC = CustomPacketPayload.codec(
			(hello, buf) -> buf.writeVarInt(hello.version).writeVarInt(hello.heroes), buf -> new Hello(buf.readVarInt(), buf.readVarInt()));

		@Override
		public Type<Hello> type() {
			return TYPE;
		}
	}

	/** Server to client: whether they move as in Deadlock here, and as which hero ("atlas"). */
	public record Steer(boolean on, String hero) implements CustomPacketPayload {
		public static final Type<Steer> TYPE = new Type<>(Identifier.fromNamespaceAndPath("deadcraft", "steer"));
		static final StreamCodec<RegistryFriendlyByteBuf, Steer> CODEC = CustomPacketPayload.codec(
			(s, buf) -> buf.writeBoolean(s.on).writeUtf(s.hero, MAX_NAME), buf -> new Steer(buf.readBoolean(), buf.readUtf(MAX_NAME)));

		@Override
		public Type<Steer> type() {
			return TYPE;
		}
	}

	/**
	 * Client to server: their hero begins moving from there, at that speed (Deadlock's units), or stops and Minecraft takes over (flying,
	 * swimming, riding). {@code session} goes up with each beginning, and everything about one names it.
	 */
	public record Moving(int session, boolean on, double x, double y, double z, double vx, double vy, double vz) implements CustomPacketPayload {
		public static final Type<Moving> TYPE = new Type<>(Identifier.fromNamespaceAndPath("deadcraft", "moving"));
		static final StreamCodec<RegistryFriendlyByteBuf, Moving> CODEC = CustomPacketPayload.codec((m, buf) -> {
			buf.writeVarInt(m.session).writeBoolean(m.on);
			for (double d : new double[] {m.x, m.y, m.z, m.vx, m.vy, m.vz}) buf.writeDouble(d);
		}, buf -> new Moving(buf.readVarInt(), buf.readBoolean(), buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readDouble()));

		@Override
		public Type<Moving> type() {
			return TYPE;
		}
	}

	/** Which of another player's steps was on someone's screen, with fractions. */
	public record Saw(int entity, int session, float step) {}

	/**
	 * Client to server: the keys of some steps ({@link dev.deadcraft.move.Referee#take}); where the player aims, at what's under their
	 * crosshair; and where they saw the others at the last of these steps, and how much earlier than that what they saw at each was
	 * ({@code ages}, steps): it's the pictures on the screen that count, and one may do for several steps.
	 */
	public record Steps(int session, int first, List<Press> presses, double[] ages, float x, float y, float z, int heard, float aimYaw, float aimPitch, List<Saw> saw) implements CustomPacketPayload {
		public static final int MOST = 64;
		/** An age goes in a byte. */
		private static final double AGES = 8;
		public static final Type<Steps> TYPE = new Type<>(Identifier.fromNamespaceAndPath("deadcraft", "steps"));
		static final StreamCodec<RegistryFriendlyByteBuf, Steps> CODEC = CustomPacketPayload.codec(Steps::write, Steps::read);

		private void write(RegistryFriendlyByteBuf buf) {
			buf.writeVarInt(session).writeVarInt(first).writeVarInt(presses.size());
			for (int i = 0; i < presses.size(); i++) {
				var p = presses.get(i);
				buf.writeByte((int) Math.clamp(Math.round(ages[i] * AGES), 0, 255)).writeFloat(p.yaw()).writeShort(p.pressed());
				if (p.aimed()) buf.writeFloat(p.aimYaw()).writeFloat(p.aimPitch());
			}
			buf.writeFloat(x).writeFloat(y).writeFloat(z);
			buf.writeVarInt(heard).writeFloat(aimYaw).writeFloat(aimPitch).writeVarInt(saw.size());
			for (var s : saw) buf.writeVarInt(s.entity).writeVarInt(s.session).writeFloat(s.step);
		}

		private static Steps read(RegistryFriendlyByteBuf buf) {
			int session = buf.readVarInt(), first = buf.readVarInt(), n = buf.readVarInt();
			if (n < 1 || n > MOST) throw new IllegalArgumentException(n + " steps");
			List<Press> presses = new ArrayList<>();
			double[] ages = new double[n];
			for (int i = 0; i < n; i++) {
				ages[i] = buf.readUnsignedByte() / AGES;
				float yaw = buf.readFloat();
				int pressed = buf.readUnsignedShort();
				presses.add((pressed & Press.AIMED) != 0 ? new Press(yaw, pressed, buf.readFloat(), buf.readFloat()) : new Press(yaw, pressed));
			}
			float x = buf.readFloat(), y = buf.readFloat(), z = buf.readFloat();
			int heard = buf.readVarInt();
			float aimYaw = buf.readFloat(), aimPitch = buf.readFloat();
			int others = buf.readVarInt();
			if (others < 0 || others > MAX_PLAYERS) throw new IllegalArgumentException(others + " others");
			List<Saw> saw = new ArrayList<>();
			for (int i = 0; i < others; i++) saw.add(new Saw(buf.readVarInt(), buf.readVarInt(), buf.readFloat()));
			return new Steps(session, first, presses, ages, x, y, z, heard, aimYaw, aimPitch, saw);
		}

		@Override
		public Type<Steps> type() {
			return TYPE;
		}
	}

	/**
	 * Server to client: where their hero really was after that step, and everything else about it ({@link dev.deadcraft.move.HeroMove#state},
	 * {@link dev.deadcraft.fight.Fighter#state}).
	 */
	public record Put(int session, int order, int step, double[] state, double[] fight) implements CustomPacketPayload {
		public static final Type<Put> TYPE = new Type<>(Identifier.fromNamespaceAndPath("deadcraft", "put"));
		static final StreamCodec<RegistryFriendlyByteBuf, Put> CODEC = CustomPacketPayload.codec((p, buf) -> {
			buf.writeVarInt(p.session).writeVarInt(p.order).writeVarInt(p.step);
			numbers(buf, p.state);
			numbers(buf, p.fight);
		}, buf -> new Put(buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), numbers(buf), numbers(buf)));

		private static void numbers(RegistryFriendlyByteBuf buf, double[] numbers) {
			buf.writeVarInt(numbers.length);
			for (double d : numbers) buf.writeDouble(d);
		}

		private static double[] numbers(RegistryFriendlyByteBuf buf) {
			int n = buf.readVarInt();
			if (n < 0 || n > 400) throw new IllegalArgumentException(n + " numbers");
			double[] numbers = new double[n];
			for (int i = 0; i < n; i++) numbers[i] = buf.readDouble();
			return numbers;
		}

		@Override
		public Type<Put> type() {
			return TYPE;
		}
	}

	/**
	 * What another player's hero does with their hands: {@link dev.deadcraft.fight.Fighter}'s bits of what happened and what they're doing, how
	 * far through reloading, and of a shot which way it was aimed, how far it may stray, and its number.
	 */
	public record Act(int happened, int doing, float reload, float aimYaw, float aimPitch, float spread, int shot) {
		public static final Act NONE = new Act(0, 0, -1, 0, 0, 0, 0);
	}

	/**
	 * Another player's hero after one of their steps. {@code happened}: {@link dev.deadcraft.move.HeroMove}'s bits; {@code placed}: it didn't
	 * get there by moving; {@code dash}: which way it dashes, radians; {@code climb}: how high the ledge is, blocks.
	 */
	public record Sight(int step, float x, float y, float z, float vx, float vy, float vz, float yaw, float pitch, int mode, boolean grounded, boolean crouched, boolean placed,
		int happened, float dash, float climb, Act act) {}

	/** Server to client: how another player's hero has just moved; nothing, if Minecraft moves them now. */
	public record Seen(int entity, int session, List<Sight> sights) implements CustomPacketPayload {
		private static final int MOST = 200;
		/** What happened that has a direction: shots, and abilities as they begin and take effect. */
		private static final int AIMED = dev.deadcraft.fight.Fighter.FIRED | dev.deadcraft.fight.Fighter.CAST * 15 | dev.deadcraft.fight.Fighter.BEGAN * 15;
		public static final Type<Seen> TYPE = new Type<>(Identifier.fromNamespaceAndPath("deadcraft", "seen"));
		static final StreamCodec<RegistryFriendlyByteBuf, Seen> CODEC = CustomPacketPayload.codec(Seen::write, Seen::read);

		private void write(RegistryFriendlyByteBuf buf) {
			buf.writeVarInt(entity).writeVarInt(session).writeVarInt(sights.size());
			for (Sight s : sights) {
				buf.writeVarInt(s.step);
				for (float f : new float[] {s.x, s.y, s.z, s.vx, s.vy, s.vz, s.yaw, s.pitch}) buf.writeFloat(f);
				buf.writeByte(s.mode | (s.grounded ? 16 : 0) | (s.crouched ? 32 : 0) | (s.placed ? 64 : 0)).writeVarInt(s.happened);
				if (s.happened != 0) buf.writeFloat(s.dash).writeFloat(s.climb);
				var a = s.act;
				buf.writeVarInt(a.happened).writeVarInt(a.doing);
				if ((a.doing & dev.deadcraft.fight.Fighter.RELOADING) != 0) buf.writeFloat(a.reload);
				if ((a.happened & AIMED) != 0) buf.writeFloat(a.aimYaw).writeFloat(a.aimPitch).writeFloat(a.spread).writeVarInt(a.shot);
			}
		}

		private static Seen read(RegistryFriendlyByteBuf buf) {
			int entity = buf.readVarInt(), session = buf.readVarInt(), n = buf.readVarInt();
			if (n < 0 || n > MOST) throw new IllegalArgumentException(n + " sights");
			List<Sight> sights = new ArrayList<>();
			for (int i = 0; i < n; i++) {
				int step = buf.readVarInt();
				float x = buf.readFloat(), y = buf.readFloat(), z = buf.readFloat(), vx = buf.readFloat(), vy = buf.readFloat(), vz = buf.readFloat(), yaw = buf.readFloat(), pitch = buf.readFloat();
				int bits = buf.readUnsignedByte(), happened = buf.readVarInt();
				sights.add(new Sight(step, x, y, z, vx, vy, vz, yaw, pitch, Math.min(bits & 15, dev.deadcraft.move.HeroMove.Mode.values().length - 1), (bits & 16) != 0, (bits & 32) != 0, (bits & 64) != 0,
					happened, happened != 0 ? buf.readFloat() : 0, happened != 0 ? buf.readFloat() : 0, act(buf)));
			}
			return new Seen(entity, session, sights);
		}

		private static Act act(RegistryFriendlyByteBuf buf) {
			int happened = buf.readVarInt(), doing = buf.readVarInt();
			float reload = (doing & dev.deadcraft.fight.Fighter.RELOADING) != 0 ? buf.readFloat() : -1;
			if ((happened & AIMED) == 0) return happened == 0 && doing == 0 ? Act.NONE : new Act(happened, doing, reload, 0, 0, 0, 0);
			return new Act(happened, doing, reload, buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readVarInt());
		}

		@Override
		public Type<Seen> type() {
			return TYPE;
		}
	}

	/** Server to client: someone's health, or their own, what shields it, and how far they've come. */
	public record Vitals(int entity, float health, float most, float barrier, int level, int souls) implements CustomPacketPayload {
		public static final Type<Vitals> TYPE = new Type<>(Identifier.fromNamespaceAndPath("deadcraft", "vitals"));
		static final StreamCodec<RegistryFriendlyByteBuf, Vitals> CODEC = CustomPacketPayload.codec(
			(v, buf) -> buf.writeVarInt(v.entity).writeFloat(v.health).writeFloat(v.most).writeFloat(v.barrier).writeVarInt(v.level).writeVarInt(v.souls),
			buf -> new Vitals(buf.readVarInt(), buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readVarInt(), buf.readVarInt()));

		@Override
		public Type<Vitals> type() {
			return TYPE;
		}
	}

	/** Server to client: they hit someone there, blocks, for so much. {@code how}: bits. */
	public record Struck(int entity, float damage, int how, float x, float y, float z) implements CustomPacketPayload {
		public static final int HEAD = 1, MELEE = 2, KILLED = 4, PARRIED = 8, ABILITY = 16;
		public static final Type<Struck> TYPE = new Type<>(Identifier.fromNamespaceAndPath("deadcraft", "struck"));
		static final StreamCodec<RegistryFriendlyByteBuf, Struck> CODEC = CustomPacketPayload.codec(
			(s, buf) -> buf.writeVarInt(s.entity).writeFloat(s.damage).writeByte(s.how).writeFloat(s.x).writeFloat(s.y).writeFloat(s.z),
			buf -> new Struck(buf.readVarInt(), buf.readFloat(), buf.readUnsignedByte(), buf.readFloat(), buf.readFloat(), buf.readFloat()));

		@Override
		public Type<Struck> type() {
			return TYPE;
		}
	}

	/** Server to client: they've been hurt, from there, blocks. {@code how}: as in {@link Struck}. */
	public record Harmed(float damage, int how, float x, float y, float z) implements CustomPacketPayload {
		public static final Type<Harmed> TYPE = new Type<>(Identifier.fromNamespaceAndPath("deadcraft", "harmed"));
		static final StreamCodec<RegistryFriendlyByteBuf, Harmed> CODEC = CustomPacketPayload.codec(
			(h, buf) -> buf.writeFloat(h.damage).writeByte(h.how).writeFloat(h.x).writeFloat(h.y).writeFloat(h.z),
			buf -> new Harmed(buf.readFloat(), buf.readUnsignedByte(), buf.readFloat(), buf.readFloat(), buf.readFloat()));

		@Override
		public Type<Harmed> type() {
			return TYPE;
		}
	}

	/**
	 * Server to client: something to be seen, an ability's or anything else's: a dagger in the air, a cloud, a ring on the ground. {@code what}
	 * names it, and the client knows what that looks like. {@code by}: whose doing it is, and {@code on}: whom it stays with, or -1. Without
	 * one it starts there, blocks, and flies that fast, blocks a second, falling faster by {@code fall}; or, for what reaches from one place to
	 * another, that's how far. {@code size}: blocks, {@code seconds}: how long. {@code id}: for {@link Gone}.
	 */
	public record Show(int id, String what, int by, int on, float x, float y, float z, float vx, float vy, float vz, float fall, float size, float seconds) implements CustomPacketPayload {
		public static final Type<Show> TYPE = new Type<>(Identifier.fromNamespaceAndPath("deadcraft", "show"));
		static final StreamCodec<RegistryFriendlyByteBuf, Show> CODEC = CustomPacketPayload.codec((s, buf) -> {
			buf.writeVarInt(s.id).writeUtf(s.what, MAX_NAME).writeVarInt(s.by).writeVarInt(s.on);
			for (float f : new float[] {s.x, s.y, s.z, s.vx, s.vy, s.vz, s.fall, s.size, s.seconds}) buf.writeFloat(f);
		}, buf -> new Show(buf.readVarInt(), buf.readUtf(MAX_NAME), buf.readVarInt(), buf.readVarInt(), buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat(),
			buf.readFloat(), buf.readFloat(), buf.readFloat()));

		@Override
		public Type<Show> type() {
			return TYPE;
		}
	}

	/** Something everyone may know the place of, now: {@code kind} "urn", "dropoff", "boss" and so on, {@code entity} whom it moves with or -1, and what to call it. */
	public record Mark(String kind, int entity, float x, float y, float z, String text) {}

	/** Server to client: all of those there are now, in place of the ones before. */
	public record Marks(List<Mark> marks) implements CustomPacketPayload {
		public static final Type<Marks> TYPE = new Type<>(Identifier.fromNamespaceAndPath("deadcraft", "marks"));
		private static final int MOST = 64;
		static final StreamCodec<RegistryFriendlyByteBuf, Marks> CODEC = CustomPacketPayload.codec((m, buf) -> {
			buf.writeVarInt(Math.min(MOST, m.marks.size()));
			m.marks.stream().limit(MOST).forEach(k -> buf.writeUtf(k.kind, MAX_NAME).writeVarInt(k.entity).writeFloat(k.x).writeFloat(k.y).writeFloat(k.z).writeUtf(k.text, MAX_NAME));
		}, buf -> {
			var marks = new ArrayList<Mark>();
			int n = Math.min(MOST, buf.readVarInt());
			for (int i = 0; i < n; i++) marks.add(new Mark(buf.readUtf(MAX_NAME), buf.readVarInt(), buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readUtf(MAX_NAME)));
			return new Marks(marks);
		});

		@Override
		public Type<Marks> type() {
			return TYPE;
		}
	}

	/** One player in the {@link Table}. {@code back}: 0 for in the match, seconds until they're back in it, {@link #OUT} or {@link #READY} (in the lobby) or {@link #WAITS} (there, and not ready). */
	public record Row(String name, String hero, int level, int souls, int kills, int falls, int back) {
		public static final int OUT = -1, READY = -2, WAITS = -3;
	}

	/** Server to client: how everyone is doing, the best first; whenever it changes, at most once a second. */
	public record Table(List<Row> rows) implements CustomPacketPayload {
		public static final Type<Table> TYPE = new Type<>(Identifier.fromNamespaceAndPath("deadcraft", "table"));
		private static final int MOST = 12;
		static final StreamCodec<RegistryFriendlyByteBuf, Table> CODEC = CustomPacketPayload.codec((t, buf) -> {
			buf.writeVarInt(Math.min(MOST, t.rows.size()));
			t.rows.stream().limit(MOST).forEach(r -> buf.writeUtf(r.name, MAX_NAME).writeUtf(r.hero, MAX_NAME).writeVarInt(r.level).writeVarInt(r.souls).writeVarInt(r.kills).writeVarInt(r.falls).writeVarInt(r.back));
		}, buf -> {
			var rows = new ArrayList<Row>();
			int n = Math.min(MOST, buf.readVarInt());
			for (int i = 0; i < n; i++) rows.add(new Row(buf.readUtf(MAX_NAME), buf.readUtf(MAX_NAME), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt()));
			return new Table(List.copyOf(rows));
		});

		@Override
		public Type<Table> type() {
			return TYPE;
		}
	}

	/** Part of a map with a name of its own, around there. */
	public record Named(String name, int x, int y, int z, int radius) {}

	/** Server to client: the map from above, a colour (RGB, 0 for nothing) for each block from its north-west corner, row by row. Once for each map; {@link #NONE} for one without. */
	public record Ground(int x, int z, int wide, int deep, int[] colours, List<Named> names) implements CustomPacketPayload {
		public static final Type<Ground> TYPE = new Type<>(Identifier.fromNamespaceAndPath("deadcraft", "ground"));
		public static final Ground NONE = new Ground(0, 0, 0, 0, new int[0], List.of());
		private static final int WIDEST = 512, MOST = 32, BYTES = 1_000_000;
		static final StreamCodec<RegistryFriendlyByteBuf, Ground> CODEC = CustomPacketPayload.codec((g, buf) -> {
			buf.writeInt(g.x).writeInt(g.z).writeVarInt(g.wide).writeVarInt(g.deep);
			var plain = new byte[g.colours.length * 3];
			for (int i = 0; i < g.colours.length; i++) for (int c = 0; c < 3; c++) plain[g.colours.length * c + i] = (byte) (g.colours[i] >> 16 - 8 * c);
			var small = new java.io.ByteArrayOutputStream();
			try (var out = new java.util.zip.DeflaterOutputStream(small)) {
				out.write(plain);
			} catch (java.io.IOException e) {
				throw new java.io.UncheckedIOException(e);
			}
			buf.writeByteArray(small.toByteArray());
			buf.writeVarInt(Math.min(MOST, g.names.size()));
			g.names.stream().limit(MOST).forEach(n -> buf.writeUtf(n.name, MAX_NAME).writeInt(n.x).writeInt(n.y).writeInt(n.z).writeVarInt(n.radius));
		}, buf -> {
			int x = buf.readInt(), z = buf.readInt(), wide = buf.readVarInt(), deep = buf.readVarInt();
			if (wide < 0 || deep < 0 || wide > WIDEST || deep > WIDEST) throw new io.netty.handler.codec.DecoderException("a map of " + wide + " by " + deep);
			var colours = new int[wide * deep];
			byte[] small = buf.readByteArray(BYTES), plain;
			try (var in = new java.util.zip.InflaterInputStream(new java.io.ByteArrayInputStream(small))) {
				plain = in.readNBytes(colours.length * 3);
			} catch (java.io.IOException e) {
				throw new io.netty.handler.codec.DecoderException("a map that can't be read", e);
			}
			if (plain.length < colours.length * 3) throw new io.netty.handler.codec.DecoderException("part of a map");
			for (int i = 0; i < colours.length; i++) colours[i] = (plain[i] & 255) << 16 | (plain[colours.length + i] & 255) << 8 | plain[colours.length * 2 + i] & 255;
			var names = new ArrayList<Named>();
			int n = Math.min(MOST, buf.readVarInt());
			for (int i = 0; i < n; i++) names.add(new Named(buf.readUtf(MAX_NAME), buf.readInt(), buf.readInt(), buf.readInt(), buf.readVarInt()));
			return new Ground(x, z, wide, deep, colours, names);
		});

		@Override
		public Type<Ground> type() {
			return TYPE;
		}
	}

	/** Server to client: that's over, there. {@code how}: 0, or the kind's own meaning (it hit someone). */
	public record Gone(int id, int how, float x, float y, float z) implements CustomPacketPayload {
		/** As {@code how}: whoever it's on can't be seen any more. It may come back, and where they are isn't said. */
		public static final int UNSEEN = -1;
		public static final Type<Gone> TYPE = new Type<>(Identifier.fromNamespaceAndPath("deadcraft", "gone"));
		static final StreamCodec<RegistryFriendlyByteBuf, Gone> CODEC = CustomPacketPayload.codec(
			(g, buf) -> buf.writeVarInt(g.id).writeVarInt(g.how).writeFloat(g.x).writeFloat(g.y).writeFloat(g.z),
			buf -> new Gone(buf.readVarInt(), buf.readVarInt(), buf.readFloat(), buf.readFloat(), buf.readFloat()));

		@Override
		public Type<Gone> type() {
			return TYPE;
		}
	}

	/** Server to client: how far they can see at night, in blocks, reached over so many ticks; 0 for no fog. */
	public record Fog(int blocks, int ticks) implements CustomPacketPayload {
		public static final Type<Fog> TYPE = new Type<>(Identifier.fromNamespaceAndPath("deadcraft", "fog"));
		static final StreamCodec<RegistryFriendlyByteBuf, Fog> CODEC = CustomPacketPayload.codec(
			(f, buf) -> buf.writeVarInt(f.blocks).writeVarInt(f.ticks), buf -> new Fog(buf.readVarInt(), buf.readVarInt()));

		@Override
		public Type<Fog> type() {
			return TYPE;
		}
	}

	/** Client to server: what a player thinks, and a JPEG of what they saw (or nothing). Added without a new version: a client asks if the server takes it. */
	public record Feedback(String text, byte[] picture, int fps, String version) implements CustomPacketPayload {
		public static final int MAX_FEEDBACK = 2000, MAX_PICTURE = 1_500_000;
		public static final Type<Feedback> TYPE = new Type<>(Identifier.fromNamespaceAndPath("deadcraft", "feedback"));
		static final StreamCodec<RegistryFriendlyByteBuf, Feedback> CODEC = CustomPacketPayload.codec(
			(f, buf) -> buf.writeUtf(f.text, MAX_FEEDBACK).writeByteArray(f.picture).writeVarInt(f.fps).writeUtf(f.version, MAX_NAME),
			buf -> new Feedback(buf.readUtf(MAX_FEEDBACK), buf.readByteArray(MAX_PICTURE), buf.readVarInt(), buf.readUtf(MAX_NAME)));

		@Override
		public Type<Feedback> type() {
			return TYPE;
		}
	}

	/** Server to client: everyone's hero, by the name their files have ("unicorn"). Always the whole list. */
	public record Heroes(Map<UUID, String> heroes) implements CustomPacketPayload {
		public static final Type<Heroes> TYPE = new Type<>(Identifier.fromNamespaceAndPath("deadcraft", "heroes"));
		static final StreamCodec<RegistryFriendlyByteBuf, Heroes> CODEC = CustomPacketPayload.codec(Heroes::write, Heroes::read);

		private void write(RegistryFriendlyByteBuf buf) {
			buf.writeVarInt(heroes.size());
			heroes.forEach((id, hero) -> buf.writeUUID(id).writeUtf(hero, MAX_NAME));
		}

		private static Heroes read(RegistryFriendlyByteBuf buf) {
			int n = buf.readVarInt();
			if (n < 0 || n > MAX_PLAYERS) throw new IllegalArgumentException(n + " heroes");
			Map<UUID, String> heroes = new HashMap<>();
			for (int i = 0; i < n; i++) {
				UUID id = buf.readUUID();
				String hero = buf.readUtf(MAX_NAME);
				// It becomes a file name.
				if (hero.matches("[a-z0-9_]+")) heroes.put(id, hero);
			}
			return new Heroes(Map.copyOf(heroes));
		}

		@Override
		public Type<Heroes> type() {
			return TYPE;
		}
	}

	/**
	 * A machine or a statue. {@code hits}: so far. {@code sweepAge}: ticks since the needle set off, or -1; it goes round
	 * every {@code sweep} ticks, and the window opens at {@code windowStart} for {@code window}.
	 */
	public record Prop(int id, boolean machine, BlockPos at, float yaw, boolean broken, int hits, int sweepAge, int sweep, int windowStart, int window) {}

	/** Server to client: every machine and statue of the match, whenever one changes. */
	public record Props(List<Prop> props) implements CustomPacketPayload {
		public static final Type<Props> TYPE = new Type<>(Identifier.fromNamespaceAndPath("deadcraft", "props"));
		static final StreamCodec<RegistryFriendlyByteBuf, Props> CODEC = CustomPacketPayload.codec(Props::write, Props::read);

		private void write(RegistryFriendlyByteBuf buf) {
			buf.writeVarInt(props.size());
			for (Prop p : props) buf.writeVarInt(p.id).writeBoolean(p.machine).writeBlockPos(p.at).writeFloat(p.yaw).writeBoolean(p.broken)
				.writeVarInt(p.hits).writeVarInt(p.sweepAge).writeVarInt(p.sweep).writeVarInt(p.windowStart).writeVarInt(p.window);
		}

		private static Props read(RegistryFriendlyByteBuf buf) {
			int n = buf.readVarInt();
			if (n < 0 || n > MAX_PROPS) throw new IllegalArgumentException(n + " props");
			List<Prop> props = new ArrayList<>();
			for (int i = 0; i < n; i++) props.add(new Prop(buf.readVarInt(), buf.readBoolean(), buf.readBlockPos(), buf.readFloat(), buf.readBoolean(),
				buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt()));
			return new Props(props);
		}

		@Override
		public Type<Props> type() {
			return TYPE;
		}
	}

	/** One of the things in an {@link Offer}. */
	public record Choice(String name, ItemStack icon, boolean enhanced) {}

	/** Server to client: pick one of these. */
	public record Offer(int id, String title, List<Choice> choices) implements CustomPacketPayload {
		public static final Type<Offer> TYPE = new Type<>(Identifier.fromNamespaceAndPath("deadcraft", "offer"));
		static final StreamCodec<RegistryFriendlyByteBuf, Offer> CODEC = CustomPacketPayload.codec(Offer::write, Offer::read);

		private void write(RegistryFriendlyByteBuf buf) {
			buf.writeVarInt(id).writeUtf(title, MAX_TEXT).writeVarInt(choices.size());
			for (Choice c : choices) {
				buf.writeUtf(c.name, MAX_TEXT);
				ItemStack.STREAM_CODEC.encode(buf, c.icon);
				buf.writeBoolean(c.enhanced);
			}
		}

		private static Offer read(RegistryFriendlyByteBuf buf) {
			int id = buf.readVarInt();
			String title = buf.readUtf(MAX_TEXT);
			int n = buf.readVarInt();
			if (n < 1 || n > 3) throw new IllegalArgumentException(n + " choices");
			List<Choice> choices = new ArrayList<>();
			for (int i = 0; i < n; i++) choices.add(new Choice(buf.readUtf(MAX_TEXT), ItemStack.STREAM_CODEC.decode(buf), buf.readBoolean()));
			return new Offer(id, title, choices);
		}

		@Override
		public Type<Offer> type() {
			return TYPE;
		}
	}

	/** Server to client: they are under attack, and one is picked for them in this many ticks. */
	public record Hurry(int id, int ticks) implements CustomPacketPayload {
		public static final Type<Hurry> TYPE = new Type<>(Identifier.fromNamespaceAndPath("deadcraft", "hurry"));
		static final StreamCodec<RegistryFriendlyByteBuf, Hurry> CODEC = CustomPacketPayload.codec((m, buf) -> buf.writeVarInt(m.id).writeVarInt(m.ticks), buf -> new Hurry(buf.readVarInt(), buf.readVarInt()));

		@Override
		public Type<Hurry> type() {
			return TYPE;
		}
	}

	/** Server to client: the offer is over; {@code index} is what they got, or -1 for nothing. */
	public record Picked(int id, int index) implements CustomPacketPayload {
		public static final Type<Picked> TYPE = new Type<>(Identifier.fromNamespaceAndPath("deadcraft", "picked"));
		static final StreamCodec<RegistryFriendlyByteBuf, Picked> CODEC = CustomPacketPayload.codec((m, buf) -> buf.writeVarInt(m.id).writeVarInt(m.index), buf -> new Picked(buf.readVarInt(), buf.readVarInt()));

		@Override
		public Type<Picked> type() {
			return TYPE;
		}
	}

	/** Server to client: what they've done in this match, or the last one, of what there is to do: a bit for each. Whenever it changes. */
	public record Todo(int done) implements CustomPacketPayload {
		public static final int STATUE = 1, MACHINE = 1 << 1, CAMP = 1 << 2, LEVEL_5 = 1 << 3, LEVEL_10 = 1 << 4, CAPTAIN = 1 << 5, WARDEN = 1 << 6, WITHER = 1 << 7, DRAGON = 1 << 8, WIN = 1 << 9;
		public static final Type<Todo> TYPE = new Type<>(Identifier.fromNamespaceAndPath("deadcraft", "todo"));
		static final StreamCodec<RegistryFriendlyByteBuf, Todo> CODEC = CustomPacketPayload.codec((m, buf) -> buf.writeVarInt(m.done), buf -> new Todo(buf.readVarInt()));

		@Override
		public Type<Todo> type() {
			return TYPE;
		}
	}

	/** Client to server: this one; or, in place of a roll's id, what a key does with a weapon. */
	public record Pick(int id, int index) implements CustomPacketPayload {
		/** What lies at one's feet, in place of one's own; begin to draw the bow; let go of it; blows are with the weapon from now on; or with the fists. */
		public static final int TAKE = -1, DRAW = -2, LOOSE = -3, BLADE = -4, FISTS = -5;
		public static final Type<Pick> TYPE = new Type<>(Identifier.fromNamespaceAndPath("deadcraft", "pick"));
		static final StreamCodec<RegistryFriendlyByteBuf, Pick> CODEC = CustomPacketPayload.codec((m, buf) -> buf.writeVarInt(m.id).writeVarInt(m.index), buf -> new Pick(buf.readVarInt(), buf.readVarInt()));

		@Override
		public Type<Pick> type() {
			return TYPE;
		}
	}
}
