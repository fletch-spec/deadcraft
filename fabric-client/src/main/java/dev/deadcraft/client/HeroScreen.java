package dev.deadcraft.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.deadcraft.client.HeroCards.Card;
import dev.deadcraft.client.hero.AbilityArt;
import dev.deadcraft.client.hero.HeroPreview;
import dev.deadcraft.client.hero.PlayerHeroes;
import dev.deadcraft.net.Payloads;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;

/**
 * F8: the six heroes to look at and choose from, with who has whom, and what there is to do in a match, ticked off as it's done. Opens by itself
 * the first time someone joins a Deadcraft game; {@link GuideScreen} is a button in it.
 */
final class HeroScreen extends Screen {
	private static final int BACK = 0xE0101318, FRAME = 0xFF5A5046, NAME = 0xFFE8DCC0, WHITE = 0xFFFFFFFF, GREY = 0xFF9AA0A8, SOULS = 0xFF7FE8D8, GOLD = 0xFFFFC23C, GREEN = 0xFF58D68A, CELL = 0x50000000;
	static final KeyMapping KEY = new KeyMapping("key.deadcraft.heroes", InputConstants.KEY_F8, KeyMapping.Category.MULTIPLAYER);
	/** Degrees a second. */
	private static final double TURNS = 24;
	/** Ticks from one hero's files being read to the next's: each is a short pause. */
	private static final int LOADS = 4;

	/** In the order of {@link Payloads.Todo}'s bits. */
	private static final String[] TODO = {"Break a statue", "Use a machine", "Beat a camp", "Reach level 5", "Reach level 10", "Defeat the Captain", "Defeat the Warden", "Defeat the Wither", "Defeat the Dragon", "Win the match"};

	/** Joined, and not shown yet. */
	private static boolean due;
	private static int done;

	private final boolean byItself;
	private final long opened = System.nanoTime();
	/** Whether they've looked at one; until then it's their own that's shown. */
	private boolean asked;
	private Card looked;
	private Button play;
	private int ticks;

	private HeroScreen(boolean byItself) {
		super(Component.literal("Heroes"));
		this.byItself = byItself;
	}

	static void register() {
		KeyMappingHelper.registerKeyMapping(KEY);
		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			if (mc.player == null || mc.gui.screen() != null) return;
			boolean asked = false;
			while (KEY.consumeClick()) asked = true;
			if (asked && ClientPlayNetworking.canSend(Payloads.Hello.TYPE) || due) mc.gui.setScreen(new HeroScreen(!asked));
			due = false;
		});
	}

	/** There once they've closed it themselves. */
	private static Path seen() {
		return FabricLoader.getInstance().getConfigDir().resolve("deadcraft-heroes-seen");
	}

	/** On joining a server that has Deadcraft. */
	static void joined() {
		due = !Files.exists(seen());
	}

	/** Nobody should be reading while a match begins; if they hadn't finished, it opens again next time. */
	static void matchStarting(Minecraft mc) {
		due = false;
		var screen = mc.gui.screen() instanceof GuideScreen guide ? guide.back : mc.gui.screen();
		if (screen instanceof HeroScreen heroes && heroes.byItself) mc.gui.setScreen(null);
	}

	static void set(Payloads.Todo now) {
		done = now.done();
	}

	static void clear() {
		done = 0;
		due = false;
	}

	// ---- where everything goes ---------------------------------------------------------------

	private static final int PAD = 6, GAP = 4, TITLE = 16, BUTTON = 20;

	/**
	 * The panel; in it a cell for each hero, {@code cell} by {@code strip}, with a {@code face} square; under those, from {@code lower} on and {@code tall}, the
	 * hero looked at, the abilities and what to do, beside one another; and the buttons at {@code foot}. {@code text}: how large words are, of the usual size.
	 */
	record Place(int left, int top, int wide, int high, int cell, int strip, int face, int lower, int tall, int model, int abilities, int todo, int foot, float text) {
		int cellX(int i) {
			return left + PAD + i * (wide - 2 * PAD - cell) / 5;
		}

		int cellY() {
			return top + TITLE;
		}

		int abilitiesX() {
			return left + PAD + model + 2 * GAP;
		}

		int todoX() {
			return abilitiesX() + abilities + 2 * GAP;
		}

		/** A line of words, and the space to the next. */
		int line() {
			return (int) Math.ceil(9 * text) + 1;
		}
	}

	/** Fits any screen Minecraft makes: at least 320 by 240. */
	static Place place(int width, int height) {
		int wide = Math.min(width - 12, 720), high = Math.min(height - 12, 400), left = (width - wide) / 2, top = (height - high) / 2;
		float text = Math.clamp(Math.min(wide / 540f, high / 300f), 0.6f, 1);
		int line = (int) Math.ceil(9 * text) + 1, inner = wide - 2 * PAD, cell = (inner - 5 * GAP) / 6;
		int face = Math.min(cell - 4, Math.round(high * 0.2f)), strip = face + 4 + 2 * line;
		int lower = top + TITLE + strip + 6, foot = top + high - PAD - BUTTON, tall = foot - 6 - lower;
		int model = inner * 23 / 100, todo = inner * 28 / 100;
		return new Place(left, top, wide, high, cell, strip, face, lower, tall, model, inner - model - todo - 4 * GAP, todo, foot, text);
	}

	private Place place() {
		return place(width, height);
	}

	// ---- who's who ---------------------------------------------------------------------------

	private String mine() {
		return minecraft.player == null ? null : PlayerHeroes.heroOf(minecraft.player.getUUID());
	}

	private boolean lobby() {
		return minecraft.player == null || SmallMap.inLobby(minecraft.player.getScoreboardName());
	}

	/** Everyone here who plays that one. */
	private List<String> players(Card card) {
		var names = new ArrayList<String>();
		if (minecraft.getConnection() != null) for (var p : minecraft.getConnection().getOnlinePlayers()) if (card.file().equals(PlayerHeroes.heroOf(p.getProfile().id()))) names.add(p.getProfile().name());
		return names;
	}

	private void look(int hero) {
		asked = true;
		looked = HeroCards.ALL.get(hero);
		say();
	}

	/** What the button says and whether it does anything. */
	private void say() {
		boolean lobby = lobby(), mine = looked.file().equals(mine());
		play.setMessage(Component.literal(mine ? "You play " + looked.name() : lobby ? "Play as " + looked.name() : "Choose in the lobby"));
		play.active = lobby && !mine;
	}

	private void choose() {
		if (minecraft.getConnection() != null) minecraft.getConnection().sendCommand("dhg hero " + looked.id());
	}

	// ---- the screen --------------------------------------------------------------------------

	@Override
	protected void init() {
		if (looked == null) looked = HeroCards.of(mine());
		if (looked == null) looked = HeroCards.ALL.getFirst();
		var at = place();
		int inner = at.wide - 2 * PAD, x = at.left + PAD, first = inner * 44 / 100, second = inner * 30 / 100;
		play = addRenderableWidget(Button.builder(Component.empty(), b -> choose()).bounds(x, at.foot, first, BUTTON).build());
		addRenderableWidget(Button.builder(Component.literal("How to play"), b -> minecraft.gui.setScreen(new GuideScreen(this))).bounds(x + first + GAP, at.foot, second, BUTTON).build());
		addRenderableWidget(Button.builder(Component.literal("Close"), b -> onClose()).bounds(x + first + second + 2 * GAP, at.foot, inner - first - second - 2 * GAP, BUTTON).build());
		say();
	}

	@Override
	public void tick() {
		var mine = HeroCards.of(mine());
		if (!asked && mine != null) looked = mine;
		say();
		if (ticks++ % LOADS != 0) return;
		if (!HeroPreview.tried(looked.file())) HeroPreview.load(looked.file());
		else for (var card : HeroCards.ALL) if (!HeroPreview.tried(card.file())) {
			HeroPreview.load(card.file());
			break;
		}
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent click, boolean twice) {
		var at = place();
		for (int i = 0; i < 6; i++) if (click.x() >= at.cellX(i) && click.x() < at.cellX(i) + at.cell && click.y() >= at.cellY() && click.y() < at.cellY() + at.strip) {
			look(i);
			return true;
		}
		return super.mouseClicked(click, twice);
	}

	@Override
	public boolean keyPressed(KeyEvent key) {
		int hero = key.key() - InputConstants.KEY_1;
		if (hero >= 0 && hero < 6) {
			look(hero);
			return true;
		}
		if (KEY.matches(key)) {
			onClose();
			return true;
		}
		return super.keyPressed(key);
	}

	@Override
	public void onClose() {
		try {
			Files.createDirectories(seen().getParent());
			if (!Files.exists(seen())) Files.createFile(seen());
		} catch (IOException e) {
			// Shown again next time, then.
		}
		super.onClose();
	}

	@Override
	public void removed() {
		HeroPreview.close();
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
		var at = place();
		g.fill(at.left - 1, at.top - 1, at.left + at.wide + 1, at.top + at.high + 1, FRAME);
		g.fill(at.left, at.top, at.left + at.wide, at.top + at.high, BACK);
		words(g, lobby() ? "Choose your hero" : "The heroes", at.left + PAD, at.top + 5, at.wide / 2, Math.min(1, at.text * 1.2f), GOLD);
		String keys = "1 to 6 to look, " + KEY.getTranslatedKeyMessage().getString() + " closes";
		words(g, keys, at.left + at.wide - PAD - Math.round(Math.min(at.wide / 2 - 2 * PAD, font.width(keys) * at.text)), at.top + 5, at.wide / 2 - 2 * PAD, at.text, GREY);
		for (int i = 0; i < 6; i++) cell(g, at, i, mouseX, mouseY);
		model(g, at);
		abilities(g, at);
		todo(g, at);
		super.extractRenderState(g, mouseX, mouseY, delta);
	}

	private void cell(GuiGraphicsExtractor g, Place at, int i, int mouseX, int mouseY) {
		var card = HeroCards.ALL.get(i);
		int x = at.cellX(i), y = at.cellY(), middle = x + at.cell / 2;
		boolean over = mouseX >= x && mouseX < x + at.cell && mouseY >= y && mouseY < y + at.strip, mine = card.file().equals(mine());
		g.fill(x, y, x + at.cell, y + at.strip, card == looked ? GOLD : over ? NAME : FRAME);
		g.fill(x + 1, y + 1, x + at.cell - 1, y + at.strip - 1, card == looked ? 0xFF2A251C : 0xFF191C22);
		var face = HeroPreview.tried(card.file()) ? HeroPreview.face(card.file()) : null;
		if (face != null) g.blit(RenderPipelines.GUI_TEXTURED, face.id(), middle - at.face / 2, y + 2, 0, 0, at.face, at.face, at.face, at.face);
		centred(g, card.name(), middle, y + at.face + 3, at.cell - 4, at.text, mine ? GREEN : NAME);
		var players = players(card);
		if (players.isEmpty()) return;
		String who = players.size() == 1 ? players.getFirst() : players.getFirst() + " +" + (players.size() - 1);
		centred(g, who, middle, y + at.face + 3 + at.line(), at.cell - 4, at.text * 0.9f, SOULS);
	}

	private void model(GuiGraphicsExtractor g, Place at) {
		int x = at.left + PAD;
		g.fill(x, at.lower, x + at.model, at.lower + at.tall, CELL);
		if (!HeroPreview.tried(looked.file())) return;
		if (HeroPreview.load(looked.file())) HeroPreview.draw(g, looked.file(), x, at.lower, x + at.model, at.lower + at.tall, (float) ((System.nanoTime() - opened) / 1e9 * TURNS % 360));
		else centred(g, "No picture: run Setup", x + at.model / 2, at.lower + at.tall / 2 - 4, at.model - 6, at.text, GREY);
	}

	private void abilities(GuiGraphicsExtractor g, Place at) {
		int x = at.abilitiesX(), row = at.tall / 4, icon = Math.min(row - 4, at.abilities / 6);
		for (int i = 0; i < 4; i++) {
			int y = at.lower + i * row, left = x + icon + 8, wide = at.abilities - icon - 11;
			g.fill(x, y, x + at.abilities, y + row - 2, CELL);
			var art = AbilityArt.get(looked.file(), i);
			if (art != null) g.blit(RenderPipelines.GUI_TEXTURED, art, x + 3, y + (row - 2 - icon) / 2, 0, 0, icon, icon, icon, icon, NAME);
			var skill = looked.skill(i);
			String level = (skill.passive() ? "always on, " : "") + "level " + looked.level(i);
			int w = Math.min(wide / 2, (int) Math.ceil(font.width(level) * at.text * 0.9f));
			words(g, level, x + at.abilities - 3 - w, y + 2, w, at.text * 0.9f, SOULS);
			words(g, skill.name, left, y + 2, wide - w - 3, at.text, NAME);
			// As large as goes into what's left.
			int room = row - 4 - at.line();
			float size = at.text;
			var lines = font.split(Component.literal(looked.lines().get(i)), (int) (wide / size));
			while (size > 0.5f && lines.size() * 9 * size > room) {
				size -= 0.05f;
				lines = font.split(Component.literal(looked.lines().get(i)), (int) (wide / size));
			}
			g.pose().pushMatrix();
			g.pose().translate(left, y + 2 + at.line());
			g.pose().scale(size, size);
			for (int k = 0; k < lines.size() && (k + 1) * 9 * size <= room + 1; k++) g.text(font, lines.get(k), 0, k * 9, WHITE, false);
			g.pose().popMatrix();
		}
	}

	private void todo(GuiGraphicsExtractor g, Place at) {
		int x = at.todoX(), row = at.tall / (TODO.length + 1), box = Math.max(4, Math.min(8, row - 3));
		g.fill(x, at.lower, x + at.todo, at.lower + at.tall, CELL);
		int many = Integer.bitCount(done & (1 << TODO.length) - 1);
		words(g, "In a match: " + many + " of " + TODO.length, x + 4, at.lower + (row - 9 * at.text) / 2 + 1, at.todo - 8, at.text, GOLD);
		for (int i = 0; i < TODO.length; i++) {
			boolean did = (done >> i & 1) != 0;
			int y = at.lower + (i + 1) * row, by = y + (row - box) / 2;
			g.fill(x + 4, by, x + 4 + box, by + box, did ? GREEN : FRAME);
			if (!did) g.fill(x + 5, by + 1, x + 3 + box, by + box - 1, 0xFF101318);
			words(g, TODO[i], x + 8 + box, y + (row - 9 * at.text) / 2 + 0.5f, at.todo - box - 12, at.text, did ? GREEN : NAME);
		}
	}

	/** Never wider than {@code most}: made smaller, then. */
	private void words(GuiGraphicsExtractor g, String text, float x, float y, int most, float size, int colour) {
		float s = Math.min(size, (float) most / Math.max(1, font.width(text)));
		g.pose().pushMatrix();
		g.pose().translate(x, y + (size - s) * 4);
		g.pose().scale(s, s);
		g.text(font, text, 0, 0, colour, true);
		g.pose().popMatrix();
	}

	private void centred(GuiGraphicsExtractor g, String text, int middle, float y, int most, float size, int colour) {
		words(g, text, middle - Math.min(most, font.width(text) * size) / 2, y, most, size, colour);
	}
}
