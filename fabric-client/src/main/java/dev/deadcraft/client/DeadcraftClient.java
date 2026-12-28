package dev.deadcraft.client;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.FloatArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import dev.deadcraft.client.fx.FxSettings;
import dev.deadcraft.client.hero.ArenaProps;
import dev.deadcraft.client.hero.HeroRenderer;
import dev.deadcraft.client.hero.PlayerHeroes;
import dev.deadcraft.net.Payloads;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

public final class DeadcraftClient implements ClientModInitializer {
	private static LiteralArgumentBuilder<FabricClientCommandSource> percent(MoveSettings s) {
		return ClientCommands.literal(s.key())
			.then(ClientCommands.argument("percent", IntegerArgumentType.integer(s.least, s.most)).executes(c -> reply(c.getSource(), s.say(IntegerArgumentType.getInteger(c, "percent")))))
			.executes(c -> reply(c.getSource(), s.say(null)));
	}

	@Override
	public void onInitializeClient() {
		ClientTickEvents.END_CLIENT_TICK.register(Follow::clientTick);
		ClientTickEvents.END_CLIENT_TICK.register(PlayerHeroes::tick);
		ClientTickEvents.END_CLIENT_TICK.register(ArenaProps::tick);
		ClientTickEvents.START_CLIENT_TICK.register(RollHud::keys);
		ClientTickEvents.START_CLIENT_TICK.register(FightKeys::hotbar);
		ClientTickEvents.START_CLIENT_TICK.register(FightKeys::take);
		ClientTickEvents.END_CLIENT_TICK.register(HeroMovement::tick);
		ClientTickEvents.END_CLIENT_TICK.register(Others::tick);
		LevelRenderEvents.COLLECT_SUBMITS.register(ArenaProps::render);
		LevelRenderEvents.COLLECT_SUBMITS.register(dev.deadcraft.client.hero.BorderWall::render);
		LevelRenderEvents.COLLECT_SUBMITS.register(MarkHud::beams);
		Payloads.register();
		PlayButton.register();
		ClientPlayNetworking.registerGlobalReceiver(Payloads.Heroes.TYPE, (heroes, context) -> PlayerHeroes.set(heroes.heroes()));
		ClientPlayNetworking.registerGlobalReceiver(Payloads.Props.TYPE, (props, context) -> {
			if (!ArenaProps.any() && props.props().stream().anyMatch(p -> p.id() < Payloads.PRACTICE)) HeroScreen.matchStarting(context.client());
			ArenaProps.set(props.props());
		});
		ClientPlayNetworking.registerGlobalReceiver(Payloads.Steer.TYPE, (steer, context) -> HeroMovement.steer(steer));
		ClientPlayNetworking.registerGlobalReceiver(Payloads.Put.TYPE, (put, context) -> HeroMovement.put(put));
		ClientPlayNetworking.registerGlobalReceiver(Payloads.Seen.TYPE, (seen, context) -> Others.seen(seen));
		ClientPlayNetworking.registerGlobalReceiver(Payloads.Vitals.TYPE, (vitals, context) -> Fights.vitals(vitals));
		ClientPlayNetworking.registerGlobalReceiver(Payloads.Struck.TYPE, (struck, context) -> Fights.struck(struck));
		ClientPlayNetworking.registerGlobalReceiver(Payloads.Harmed.TYPE, (harmed, context) -> Fights.harmed(harmed));
		ClientPlayNetworking.registerGlobalReceiver(Payloads.Show.TYPE, (show, context) -> Shows.show(show));
		ClientPlayNetworking.registerGlobalReceiver(Payloads.Gone.TYPE, (gone, context) -> Shows.gone(gone));
		ClientPlayNetworking.registerGlobalReceiver(Payloads.Marks.TYPE, (marks, context) -> Marks.set(marks));
		ClientPlayNetworking.registerGlobalReceiver(Payloads.Table.TYPE, (table, context) -> SmallMap.set(table));
		ClientPlayNetworking.registerGlobalReceiver(Payloads.Todo.TYPE, (todo, context) -> HeroScreen.set(todo));
		ClientPlayNetworking.registerGlobalReceiver(Payloads.Ground.TYPE, (ground, context) -> SmallMap.set(ground));
		ClientPlayNetworking.registerGlobalReceiver(Payloads.Fog.TYPE, (fog, context) -> NightFog.set(fog));
		ClientPlayNetworking.registerGlobalReceiver(Payloads.Offer.TYPE, (offer, context) -> RollHud.open(offer));
		ClientPlayNetworking.registerGlobalReceiver(Payloads.Hurry.TYPE, (hurry, context) -> RollHud.hurry(hurry));
		ClientPlayNetworking.registerGlobalReceiver(Payloads.Picked.TYPE, (picked, context) -> RollHud.picked(picked));
		ClientPlayConnectionEvents.JOIN.register((listener, sender, mc) -> {
			if (!ClientPlayNetworking.canSend(Payloads.Hello.TYPE)) return;
			sender.sendPacket(new Payloads.Hello(Payloads.VERSION, HeroRenderer.exported()));
			HeroScreen.joined();
		});
		ClientPlayConnectionEvents.DISCONNECT.register((listener, mc) -> mc.execute(() -> {
			PlayerHeroes.clear();
			ArenaProps.clear();
			RollHud.clear();
			Others.clear();
			NightFog.clear();
			SmallMap.clear();
			HeroMovement.clear();
			Fights.clear();
			HeroScreen.clear();
		}));
		// The server does it; here it's only said that the button was pressed.
		net.fabricmc.fabric.api.event.player.UseItemCallback.EVENT.register((player, level, hand) -> {
			var stack = player.getItemInHand(hand);
			boolean ours = level.isClientSide() && HeroMovement.fighting() && (hand == net.minecraft.world.InteractionHand.OFF_HAND && dev.deadcraft.net.Uses.weapon(stack) || dev.deadcraft.net.Uses.supply(stack));
			if (!ours) return net.minecraft.world.InteractionResult.PASS;
			// Drawn and let go by our own word for it.
			if (hand == net.minecraft.world.InteractionHand.OFF_HAND && !stack.is(net.minecraft.world.item.Items.TRIDENT) && dev.deadcraft.net.Uses.weapon(stack)) {
				FightKeys.clicked();
				return net.minecraft.world.InteractionResult.FAIL;
			}
			return player.getCooldowns().isOnCooldown(stack) ? net.minecraft.world.InteractionResult.FAIL : net.minecraft.world.InteractionResult.SUCCESS;
		});
		GuideScreen.register();
		HeroScreen.register();
		DashKey.register();
		FightKeys.register();
		FightHud.register();
		SmallMap.register();
		FeedbackScreen.register();
		dev.deadcraft.client.fx.Effects.register();
		dev.deadcraft.client.fx.HazeFx.register();
		dev.deadcraft.client.fx.AbramsFx.register();
		dev.deadcraft.client.fx.InfernusFx.register();
		dev.deadcraft.client.fx.SevenFx.register();
		dev.deadcraft.client.fx.WraithFx.register();
		dev.deadcraft.client.fx.CelesteSpellFx.register();
		MobDamage.load(net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir().resolve("deadcraft-combat.properties"));
		HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("deadcraft", "marks"), (graphics, delta) -> MarkHud.draw(graphics));
		HudElementRegistry.attachElementAfter(net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements.HOTBAR, Identifier.fromNamespaceAndPath("deadcraft", "items"), (graphics, delta) -> RollHud.hotbar(graphics));
		HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("deadcraft", "roll"), (graphics, delta) -> RollHud.draw(graphics));
		HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("deadcraft", "test_hud"), (graphics, delta) -> TestHud.draw(graphics));
		HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("deadcraft", "movement"), (graphics, delta) -> HeroMovement.draw(graphics));
		HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("deadcraft", "crosshair"), (graphics, delta) -> TestHud.crosshair(graphics));
		ClientCommandRegistrationCallback.EVENT.register((dispatcher, context) -> dispatcher.register(
			ClientCommands.literal("deadcraft")
				.then(ClientCommands.literal("anchor").executes(c -> reply(c.getSource(), Follow.anchor())))
				.then(ClientCommands.literal("on").executes(c -> reply(c.getSource(), Follow.setEnabled(true))))
				.then(ClientCommands.literal("off").executes(c -> reply(c.getSource(), Follow.setEnabled(false))))
				.then(ClientCommands.literal("move")
					.then(ClientCommands.literal("on").executes(c -> reply(c.getSource(), HeroMovement.turn(true))))
					.then(ClientCommands.literal("off").executes(c -> reply(c.getSource(), HeroMovement.turn(false))))
					.then(ClientCommands.literal("course").executes(c -> reply(c.getSource(), HeroMovement.course())))
					.then(ClientCommands.literal("info").executes(c -> reply(c.getSource(), HeroMovement.info())))
					.then(ClientCommands.literal("reset").executes(c -> reply(c.getSource(), HeroMovement.reset())))
					.then(percent(MoveSettings.RING))
					.then(percent(MoveSettings.SOUND))
					.then(percent(MoveSettings.LAG))
					.then(ClientCommands.literal("set").then(ClientCommands.argument("number", StringArgumentType.word())
						.suggests((c, b) -> net.minecraft.commands.SharedSuggestionProvider.suggest(dev.deadcraft.move.Feel.names(), b))
						.executes(c -> reply(c.getSource(), HeroMovement.number(StringArgumentType.getString(c, "number"), null)))
						.then(ClientCommands.argument("value", FloatArgumentType.floatArg(0, 10000))
							.executes(c -> reply(c.getSource(), HeroMovement.number(StringArgumentType.getString(c, "number"), (double) FloatArgumentType.getFloat(c, "value")))))))
					.executes(c -> reply(c.getSource(), HeroMovement.status())))
				.then(ClientCommands.literal("camera")
					.then(ClientCommands.literal("on").executes(c -> reply(c.getSource(), Follow.camera(true))))
					.then(ClientCommands.literal("off").executes(c -> reply(c.getSource(), Follow.camera(false))))
					.then(ClientCommands.argument("distance", FloatArgumentType.floatArg(0, 1000))
						.then(ClientCommands.argument("right", FloatArgumentType.floatArg(-500, 500))
							.then(ClientCommands.argument("up", FloatArgumentType.floatArg(-500, 500))
								.executes(c -> reply(c.getSource(), Follow.camera(FloatArgumentType.getFloat(c, "distance"),
									FloatArgumentType.getFloat(c, "right"), FloatArgumentType.getFloat(c, "up")))))))
					.executes(c -> reply(c.getSource(), Follow.camera(null))))
				.then(ClientCommands.literal("look")
					.then(ClientCommands.literal("raw").executes(c -> reply(c.getSource(), Follow.look(true))))
					.then(ClientCommands.literal("deadlock").executes(c -> reply(c.getSource(), Follow.look(false))))
					.then(ClientCommands.literal("recalibrate").executes(c -> reply(c.getSource(), Follow.lookRecalibrate())))
					.executes(c -> reply(c.getSource(), Follow.look(null))))
				.then(ClientCommands.literal("delay")
					.then(ClientCommands.argument("ms", FloatArgumentType.floatArg(0, 100))
						.executes(c -> reply(c.getSource(), Follow.delay(FloatArgumentType.getFloat(c, "ms")))))
					.executes(c -> reply(c.getSource(), Follow.delay(null))))
				.then(ClientCommands.literal("hud").executes(c -> reply(c.getSource(), TestHud.toggle())))
				.then(ClientCommands.literal("fx")
					.then(ClientCommands.literal("bloom").then(ClientCommands.argument("strength", FloatArgumentType.floatArg(0, FxSettings.MAX_BLOOM))
						.executes(c -> reply(c.getSource(), FxSettings.setBloom(FloatArgumentType.getFloat(c, "strength"))))))
					.then(ClientCommands.literal("brightness").then(ClientCommands.argument("factor", FloatArgumentType.floatArg(FxSettings.MIN_SCALE, FxSettings.MAX_SCALE))
						.executes(c -> reply(c.getSource(), FxSettings.setBrightness(FloatArgumentType.getFloat(c, "factor"))))))
					.then(ClientCommands.literal("size").then(ClientCommands.argument("factor", FloatArgumentType.floatArg(FxSettings.MIN_SCALE, FxSettings.MAX_SCALE))
						.executes(c -> reply(c.getSource(), FxSettings.setSize(FloatArgumentType.getFloat(c, "factor"))))))
					.then(ClientCommands.literal("reset").executes(c -> reply(c.getSource(), FxSettings.reset())))
					.executes(c -> reply(c.getSource(), FxSettings.status())))
				.then(ClientCommands.literal("damage")
					.then(ClientCommands.argument("scale", FloatArgumentType.floatArg(0, MobDamage.MAX_SCALE))
						.executes(c -> reply(c.getSource(), MobDamage.setScale(FloatArgumentType.getFloat(c, "scale")))))
					.executes(c -> reply(c.getSource(), MobDamage.status())))
				.then(ClientCommands.literal("hero")
					.then(ClientCommands.literal("scale").then(ClientCommands.argument("factor", FloatArgumentType.floatArg(0.25f, 4f))
						.executes(c -> reply(c.getSource(), Follow.heroScale(FloatArgumentType.getFloat(c, "factor"))))))
					.then(ClientCommands.argument("name", StringArgumentType.word())
						.executes(c -> reply(c.getSource(), Follow.hero(StringArgumentType.getString(c, "name")))))
					.executes(c -> reply(c.getSource(), Follow.hero(null))))
				.then(ClientCommands.literal("overlay")
					.then(ClientCommands.literal("on").executes(c -> reply(c.getSource(), Follow.setOverlay(true))))
					.then(ClientCommands.literal("off").executes(c -> reply(c.getSource(), Follow.setOverlay(false)))))
				.executes(c -> reply(c.getSource(), Follow.status()))));
	}

	private static int reply(net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource source, String text) {
		source.sendFeedback(Component.literal(text));
		return Command.SINGLE_SUCCESS;
	}
}
