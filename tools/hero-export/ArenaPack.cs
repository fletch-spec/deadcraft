using ValveKeyValue;
using SkiaSharp;
using SteamDatabase.ValvePak;
using ValveResourceFormat;
using ValveResourceFormat.IO;
using ValveResourceFormat.ResourceTypes;

namespace Deadcraft.HeroExport;

/// <summary>
/// What a match puts in a Minecraft arena, from the player's own Deadlock: the Sinner's Sacrifice machine and the golden
/// statue (packs like the heroes', <c>prop_*.dchero</c>), Street Brawl's item roll (<c>roll_*.png</c>), and the shop's pictures of items (<c>items/upgrade_*.png</c>).
/// </summary>
internal static class ArenaPack
{
	private static readonly (string Name, string Model, int Triangles, (string, bool)[] Clips)[] Props =
	[
		("prop_sacrifice", "models/props_gameplay/sinners_sacrifice_vault/sinners_sacrifice.vmdl", 24000,
			[("idle", true), ("light_hit_back", false), ("light_hit_left", false), ("light_hit_right", false), ("big_hit_back", false), ("big_hit_left", false),
				("big_hit_right", false), ("vault_death_intro", false), ("vault_death_broken", false)]),
		("prop_statue", "models/props_gameplay/item_container_breakable/item_container.vmdl", 12000, []),
	];

	/// <summary>The wheels are 4500 pixels across in Deadlock, some 80 MB each on the graphics card.</summary>
	private const int MaxImage = 1800;
	private const string Brawl = "panorama/images/hud/brawl/";
	/// <summary>The last is the one whose presence says all are there.</summary>
	private static readonly (string Name, string Image)[] Images =
	[
		("roll_wheel_centre", Brawl + "brawl_sigil_center_psd"), ("roll_wheel_inner", Brawl + "brawl_sigil_inner_psd"),
		("roll_wheel_blurred", Brawl + "brawl_sigil_inner_blurred_psd"), ("roll_wheel_outer", Brawl + "brawl_sigil_outer_psd"),
		("roll_ring_rare", Brawl + "rings/ring_outer_rare_psd"), ("roll_ring", Brawl + "rings/ring_background_psd"),
	];

	/// <summary>Across, pixels; and the one written last.</summary>
	private const int ItemSize = 128;
	private const string LastItem = "complete.txt";

	public static bool IsCurrent(string folder) =>
		File.Exists(Path.Combine(folder, "items", LastItem)) && Props.All(p => HeroPack.IsCurrent(Path.Combine(folder, p.Name + ".dchero"))) && File.Exists(Path.Combine(folder, Images[^1].Name + ".png"));

	/// <summary>Every item in the shop that has a picture: which of them our game uses is the game's to know.</summary>
	private static void Items(GameFileLoader loader, KVObject abilities, string outDir)
	{
		string folder = Path.Combine(outDir, "items");
		Directory.CreateDirectory(folder);
		int n = 0;
		foreach (var (name, item) in abilities)
		{
			if (!name.StartsWith("upgrade_") || item.ValueType != KVValueType.Collection || !item.TryGetValue("m_strShopIconLarge", out var named) && !item.TryGetValue("m_strAbilityImage", out named)) continue;
			string path = ((string)named).Replace("file://{images}/", "panorama/images/").Replace(".psd", "_psd.vtex").Replace(".png", "_png.vtex");
			if (!path.Contains("/items/") || loader.LoadFileCompiled(path)?.DataBlock is not Texture texture) continue;
			using var full = texture.GenerateBitmap();
			using var small = full.Resize(new SKImageInfo(ItemSize, ItemSize, SKColorType.Rgba8888, SKAlphaType.Unpremul), new SKSamplingOptions(SKFilterMode.Linear, SKMipmapMode.Linear));
			using var png = small.Encode(SKEncodedImageFormat.Png, 100);
			File.WriteAllBytes(Path.Combine(folder, name + ".png"), png.ToArray());
			n++;
		}
		File.WriteAllText(Path.Combine(folder, LastItem), $"{n} items\n");
		Console.WriteLine($"{n} items' pictures");
	}

	public static void Write(Package package, GameFileLoader loader, KVObject abilities, string outDir, string glbDir)
	{
		Items(loader, abilities, outDir);
		foreach (var prop in Props)
		{
			var resource = loader.LoadFileCompiled(prop.Model) ?? throw new InvalidOperationException($"could not load {prop.Model}");
			string glb = Path.Combine(glbDir, prop.Name + ".glb");
			new GltfModelExporter(loader) { ExportAnimations = true, ExportMaterials = true, ProgressReporter = new Progress<string>(Console.WriteLine) }
				.Export(resource, glb, CancellationToken.None);
			HeroPack.Write(glb, Path.Combine(outDir, prop.Name + ".dchero"), prop.Triangles, HeroPack.HiddenParts((Model)resource.DataBlock!), loader, prop.Clips);
		}
		foreach (var (name, image) in Images)
		{
			var entry = package.FindEntry(image + ".vtex_c") ?? throw new InvalidOperationException($"no {image} in this Deadlock");
			package.ReadEntry(entry, out byte[] bytes);
			using var resource = new Resource();
			resource.Read(new MemoryStream(bytes));
			using var full = ((Texture)resource.DataBlock!).GenerateBitmap();
			float scale = Math.Min(1, (float)MaxImage / Math.Max(full.Width, full.Height));
			using var bitmap = full.Resize(new SKImageInfo((int)(full.Width * scale), (int)(full.Height * scale), SKColorType.Rgba8888, SKAlphaType.Unpremul),
				new SKSamplingOptions(SKFilterMode.Linear, SKMipmapMode.Linear));
			using var png = bitmap.Encode(SKEncodedImageFormat.Png, 100);
			File.WriteAllBytes(Path.Combine(outDir, name + ".png"), png.ToArray());
			Console.WriteLine($"{name}: {bitmap.Width}x{bitmap.Height}");
		}
	}
}
