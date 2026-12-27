package dev.deadcraft.net;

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
	public static final int VERSION = 2;
	private static final int MAX_PLAYERS = 200, MAX_NAME = 32, MAX_PROPS = 1000, MAX_TEXT = 200;
	/** Machines and statues with ids from here on are in the lobby, to try. */
	public static final int PRACTICE = 1000;
	private static boolean registered;

	private Payloads() {}

	public static synchronized void register() {
		if (registered) return;
		registered = true;
		PayloadTypeRegistry.serverboundPlay().register(Hello.TYPE, Hello.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Pick.TYPE, Pick.CODEC);
		PayloadTypeRegistry.serverboundPlay().registerLarge(Feedback.TYPE, Feedback.CODEC, Feedback.MAX_PICTURE + 20_000);
		PayloadTypeRegistry.serverboundPlay().register(Moved.TYPE, Moved.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(Moves.TYPE, Moves.CODEC);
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

	/** Server to client: whether they can dash and jump in the air. {@code stamina}: how many times before it has to come back, 0 for not at all; {@code regen}: ticks for one to come back. */
	public record Moves(int stamina, int regen) implements CustomPacketPayload {
		public static final Type<Moves> TYPE = new Type<>(Identifier.fromNamespaceAndPath("deadcraft", "moves"));
		static final StreamCodec<RegistryFriendlyByteBuf, Moves> CODEC = CustomPacketPayload.codec(
			(m, buf) -> buf.writeVarInt(m.stamina).writeVarInt(m.regen), buf -> new Moves(buf.readVarInt(), buf.readVarInt()));

		@Override
		public Type<Moves> type() {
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

	/** Client to server: they just dashed, or jumped in the air. */
	public record Moved(boolean dash) implements CustomPacketPayload {
		public static final Type<Moved> TYPE = new Type<>(Identifier.fromNamespaceAndPath("deadcraft", "moved"));
		static final StreamCodec<RegistryFriendlyByteBuf, Moved> CODEC = CustomPacketPayload.codec(
			(m, buf) -> buf.writeBoolean(m.dash), buf -> new Moved(buf.readBoolean()));

		@Override
		public Type<Moved> type() {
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

	/** Client to server: this one. */
	public record Pick(int id, int index) implements CustomPacketPayload {
		public static final Type<Pick> TYPE = new Type<>(Identifier.fromNamespaceAndPath("deadcraft", "pick"));
		static final StreamCodec<RegistryFriendlyByteBuf, Pick> CODEC = CustomPacketPayload.codec((m, buf) -> buf.writeVarInt(m.id).writeVarInt(m.index), buf -> new Pick(buf.readVarInt(), buf.readVarInt()));

		@Override
		public Type<Pick> type() {
			return TYPE;
		}
	}
}
