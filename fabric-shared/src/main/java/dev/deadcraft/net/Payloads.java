package dev.deadcraft.net;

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
	public static final int VERSION = 1;
	private static final int MAX_PLAYERS = 200, MAX_NAME = 32;
	private static boolean registered;

	private Payloads() {}

	public static synchronized void register() {
		if (registered) return;
		registered = true;
		PayloadTypeRegistry.serverboundPlay().register(Hello.TYPE, Hello.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(Heroes.TYPE, Heroes.CODEC);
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
}
