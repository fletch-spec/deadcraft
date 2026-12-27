using System.IO.Compression;
using System.Text;
using System.Text.RegularExpressions;
using SteamDatabase.ValvePak;
using ValveKeyValue;
using ValveResourceFormat;
using ValveResourceFormat.IO;
using ValveResourceFormat.ResourceTypes;

namespace Deadcraft.HeroExport;

/// <summary>
/// Packs the sounds of moving and fighting for the Minecraft client (fabric-client's MoveSounds), from the player's own Deadlock install;
/// never committed. Zips: movement.dcsounds (what everyone shares) and &lt;hero&gt;.dcsounds, each holding
/// <code>
/// manifest.txt   "version 3", then per layer of a sound "event &lt;name&gt; &lt;dB&gt; &lt;pitch&gt; &lt;pitch from&gt; &lt;pitch to&gt; &lt;chance&gt; &lt;clip,clip,...&gt;"
///                (one of the clips each time; layers play together), and "cue &lt;animation&gt; &lt;0..1&gt; &lt;event&gt;" for the sounds
///                Deadlock's animations start themselves: steps, cloth, climbs; the abilities' events by Deadlock's own names
/// &lt;n&gt;.pcm        a clip: 44.1 kHz, 16 bit, one channel
/// </code>
/// </summary>
internal static class SoundPack
{
	private const string Version = "version 3";
	public const string Shared = "movement.dcsounds";

	private static readonly Dictionary<string, string> Events = new()
	{
		["jump"] = "Player.Jump", ["dash_jump"] = "Player.Dash.Jump", ["air_jump"] = "Player.Jump.Air", ["wall_jump"] = "Player.WallJump",
		["dash"] = "Player.Dash.Ground", ["air_dash"] = "Player.Dash.Air",
		["slide_start"] = "Player.Slide.Enter", ["slide_loop"] = "Player.Slide.Lp", ["slide_stop"] = "Player.Slide.Exit",
		["melee_hold"] = "Player.Melee.Hold.Shared", ["melee_dash"] = "Player.Melee.Dash.Ground", ["melee_air_dash"] = "Player.Melee.Dash.Air",
		["melee_hit"] = "Ability.Melee.Impact.Player", ["melee_hit_heavy"] = "Ability.Melee.Impact.Heavy.Player",
		["parry"] = "Player.Melee.Parry.Shared", ["parry_won"] = "Player.Melee.Parry.Success.Shared",
		["bullet_hit"] = "Player.Bullet.Impact.Hero", ["bullet_hit_large"] = "Player.Bullet.Impact.Hero.Large",
		["last_hit"] = "LastHit.Default",
	};

	/// <summary>What Base.Footsteps calls the ground, for as many kinds as Minecraft's blocks tell apart.</summary>
	private static readonly string[] Grounds = ["concrete", "dirt", "wood", "metal", "snow", "glass"];

	/// <summary>The names in a hero's sound events and animation tags.</summary>
	private static readonly Dictionary<string, string> Tags = new()
	{
		["footstep"] = "Footstep", ["mvmt_short"] = "Movement.Short", ["mvmt_long"] = "Movement.Long", ["mantle"] = "Mantle", ["jumpland"] = "JumpLand",
		["dash_sweetener"] = "Dash.Sweetener",
	};

	/// <summary>A hero's gun and fists: the first of these names they have.</summary>
	private static readonly Dictionary<string, string[]> Gun = new()
	{
		["fire"] = ["Wpn.Fire.Main", "Wpn.Fire"], ["fire_first"] = ["Wpn.Fire.First"], ["fire_release"] = ["Wpn.Fire.Release"], ["reload"] = ["Wpn.Reload.Start"],
		["reload_end"] = ["Wpn.Reload.End"], ["reload_round"] = ["Wpn.Reload.Round"], ["swing"] = ["Melee.Swing"], ["swing_heavy"] = ["Melee.Swing.Charged"],
	};

	private static readonly Dictionary<string, string> Names = new()
	{
		["unicorn"] = "Unicorn", ["haze"] = "Haze", ["inferno"] = "Infernus", ["atlas"] = "Abrams", ["gigawatt"] = "Seven", ["wraith"] = "Wraith",
	};

	public static bool IsCurrent(string file)
	{
		if (!File.Exists(file)) return false;
		try
		{
			using var zip = ZipFile.OpenRead(file);
			using var reader = new StreamReader(zip.GetEntry("manifest.txt")!.Open());
			return reader.ReadLine() == Version;
		}
		catch (Exception e) when (e is InvalidDataException or IOException or NullReferenceException)
		{
			return false;
		}
	}

	public static void WriteShared(Package package, GameFileLoader loader, string outPath)
	{
		var all = All(package, loader);
		using var pack = new Writer(package, outPath);
		foreach (var (name, source) in Events) pack.Event(all, name, source);
		foreach (string ground in Grounds) pack.Clips($"ground_{ground}", 0, Files(Find(all, "Base.Footsteps", "vsnd_files_footstep_" + ground)));
	}

	public static void Write(Package package, GameFileLoader loader, string hero, string modelPath, IEnumerable<KVObject> abilities, string outPath)
	{
		if (!Names.TryGetValue(hero, out var called)) return;
		var all = All(package, loader);
		using var pack = new Writer(package, outPath);
		foreach (var (tag, source) in Tags) pack.Event(all, tag, called + "." + source);
		foreach (var (name, sources) in Gun)
			if (sources.FirstOrDefault(s => all.ContainsKey(called + "." + s)) is { } source) pack.Event(all, name, called + "." + source);
		foreach (string name in abilities.SelectMany(Texts).Where(all.ContainsKey).Distinct(StringComparer.OrdinalIgnoreCase)) pack.Event(all, name, name);
		string folder = modelPath[..(modelPath.LastIndexOf('/') + 1)] + "clips/";
		foreach (var entry in package.Entries!.GetValueOrDefault("vnmclip_c") ?? [])
		{
			if (entry.DirectoryName + "/" != folder || entry.FileName.Contains('.')) continue;
			if (!FxPack.Data(loader, folder + entry.FileName + ".vnmclip").TryGetValue("m_events", out var events)) continue;
			foreach (var e in events.Values)
			{
				if (!e.TryGetValue("_class", out var kind) || (string)kind != "CNmTaggedSoundEvent" || !Tags.ContainsKey((string)e["m_name"])) continue;
				pack.Line($"cue {entry.FileName} {(float)e["m_flStartTime"]["m_flValue"]:0.####} {(string)e["m_name"]}");
			}
		}
	}

	/// <summary>Everything written anywhere in it.</summary>
	private static IEnumerable<string> Texts(KVObject node)
	{
		foreach (var (_, child) in node.Children)
		{
			if (child.IsCollection || child.IsArray) foreach (string text in Texts(child)) yield return text;
			else if (child.ValueType == KVValueType.String) yield return (string)child;
		}
	}

	private static Dictionary<string, KVObject> All(Package package, GameFileLoader loader)
	{
		var all = new Dictionary<string, KVObject>(StringComparer.OrdinalIgnoreCase);
		foreach (var file in package.Entries!["vsndevts_c"])
		{
			string path = file.GetFullPath();
			if (!Regex.IsMatch(path, "^soundevents/(player|gameplay|base/|hero/)")) continue;
			foreach (var (name, e) in FxPack.Data(loader, path[..^2])) all.TryAdd(name, e);
		}
		return all;
	}

	/// <summary>A sound's own setting, or that of the one it's based on.</summary>
	private static KVObject? Find(Dictionary<string, KVObject> all, string name, string key)
	{
		for (int deep = 0; deep < 8 && all.TryGetValue(name, out var e); deep++)
		{
			if (e.TryGetValue(key, out var value)) return value;
			if (!e.TryGetValue("base", out var from) || from.Count > 0) break;
			name = (string)from;
		}
		return null;
	}

	private static float Number(Dictionary<string, KVObject> all, string name, string key, float otherwise) => Find(all, name, key) is { } value ? (float)value : otherwise;

	private static List<string> Files(KVObject? value) => value == null ? [] : value.Count > 0 ? value.Values.Select(v => (string)v).ToList() : [(string)value];

	private sealed class Writer : IDisposable
	{
		private readonly Package package;
		private readonly string path;
		private readonly ZipArchive zip;
		private readonly StringBuilder manifest = new(Version + "\n");
		private readonly Dictionary<string, int> clips = [];

		public Writer(Package package, string path)
		{
			this.package = package;
			this.path = path;
			zip = new ZipArchive(File.Create(path + ".new"), ZipArchiveMode.Create);
		}

		public void Line(FormattableString line) => manifest.Append(FormattableString.Invariant(line)).Append('\n');

		public void Event(Dictionary<string, KVObject> all, string name, string source)
		{
			if (!all.ContainsKey(source)) return;
			float volume = Number(all, source, "volume", 0) + Number(all, source, "volume_offset_player", 0), pitch = Number(all, source, "pitch", 1);
			float from = Number(all, source, "pitch_rand_min", 0), to = Number(all, source, "pitch_rand_max", 0);
			for (int track = 1; track <= 3; track++)
			{
				var files = Files(Find(all, source, track == 1 ? "vsnd_files" : $"track_{track}.track_vsnd_files"));
				float chance = Number(all, source, $"track_{track}.track_percent_chance_to_play", 1);
				Clips(name, volume + Number(all, source, $"track_{track}.vsnd_track_vol_offset_db", 0), files, pitch, from, to, chance);
			}
		}

		public void Clips(string name, float volume, List<string> files, float pitch = 1, float from = 0, float to = 0, float chance = 1)
		{
			var made = files.Select(Clip).Where(n => n >= 0).ToList();
			if (made.Count > 0) Line($"event {name} {volume:0.##} {pitch:0.###} {from:0.###} {to:0.###} {chance:0.##} {string.Join(",", made)}");
		}

		private int Clip(string file)
		{
			if (clips.TryGetValue(file, out int n)) return n;
			var entry = package.FindEntry(file + "_c");
			if (entry == null) return clips[file] = -1;
			package.ReadEntry(entry, out byte[] bytes);
			using var resource = new Resource { FileName = file };
			resource.Read(new MemoryStream(bytes));
			var sound = (Sound)resource.DataBlock!;
			short[] samples = AudioDecoder.Mono(sound.GetSound(), "." + sound.SoundType.ToString().ToLowerInvariant());
			n = clips.Values.Append(-1).Max() + 1;
			using var stream = zip.CreateEntry(n + ".pcm", CompressionLevel.Fastest).Open();
			stream.Write(System.Runtime.InteropServices.MemoryMarshal.AsBytes(samples.AsSpan()));
			return clips[file] = n;
		}

		public void Dispose()
		{
			using (var writer = new StreamWriter(zip.CreateEntry("manifest.txt").Open())) writer.Write(manifest);
			zip.Dispose();
			// Only once it's whole.
			File.Move(path + ".new", path, true);
			Console.WriteLine($"wrote {path} ({new FileInfo(path).Length / 1024} KiB, {clips.Count} clips)");
		}
	}
}
