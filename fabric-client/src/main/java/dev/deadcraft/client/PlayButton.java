package dev.deadcraft.client;

import dev.deadcraft.net.Payloads;
import java.io.IOException;
import java.nio.file.Files;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.components.toasts.SystemToast;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.FlatLevelSource;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.flat.FlatLevelGeneratorPresets;
import net.minecraft.world.level.levelgen.presets.WorldPresets;

/** "Play Deadcraft" on the title screen: opens the world for matches, made the first time. Alone against bots, or with friends once it's opened to them. */
final class PlayButton {
	static final String WORLD = "Deadcraft";

	private PlayButton() {}

	static void register() {
		// The world's game is the server mod's.
		if (!FabricLoader.getInstance().isModLoaded("deadcraft-server")) return;
		ScreenEvents.AFTER_INIT.register((mc, screen, width, height) -> {
			if (screen instanceof TitleScreen) Screens.getWidgets(screen).add(Button.builder(Component.literal("Play Deadcraft"), b -> play(mc, screen))
				.bounds(width / 2 - 100, height / 4 + 24, 200, 20)
				.tooltip(Tooltip.create(Component.literal("Your own match world, against bots or with friends"))).build());
		});
	}

	static void play(Minecraft mc, Screen from) {
		var folder = mc.getLevelSource().getLevelPath(WORLD);
		if (Files.exists(folder.resolve("level.dat"))) {
			mc.createWorldOpenFlows().openWorld(WORLD, () -> mc.gui.setScreen(from));
			return;
		}
		try {
			// There before the world opens, so it opens in the city.
			Files.createDirectories(folder);
			Files.writeString(folder.resolve(Payloads.MATCH_WORLD), "Deadcraft: this world is for matches.\n");
		} catch (IOException e) {
			SystemToast.onWorldAccessFailure(mc, WORLD);
			return;
		}
		var settings = new LevelSettings(WORLD, GameType.ADVENTURE, new LevelSettings.DifficultySettings(Difficulty.NORMAL, false, false), true, WorldDataConfiguration.DEFAULT);
		mc.createWorldOpenFlows().createFreshLevel(WORLD, settings, new WorldOptions(0, false, false), registries -> {
			var empty = registries.lookupOrThrow(Registries.FLAT_LEVEL_GENERATOR_PRESET).getOrThrow(FlatLevelGeneratorPresets.THE_VOID).value().settings();
			return registries.lookupOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.FLAT).value().createWorldDimensions()
				.replaceOverworldGenerator(registries, new FlatLevelSource(empty));
		}, from);
	}
}
