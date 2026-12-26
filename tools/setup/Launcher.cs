using System.Diagnostics;
using System.Reflection;
using System.Security.Cryptography;
using System.Text.Json;
using System.Text.Json.Nodes;

namespace Deadcraft.Setup;

/// <summary>A problem to show the player as it is, without the technical details.</summary>
public sealed class SetupException(string message) : Exception(message);

/// <summary>Adds Deadcraft to the Minecraft launcher, as Fabric's own installer would.</summary>
public static class Launcher
{
	private const string Minecraft = "26.3", FabricLoader = "0.19.5";
	// The one the mod is built against, from Modrinth.
	private const string FabricApi = "https://cdn.modrinth.com/data/P7dR8mSH/versions/v2j28coa/fabric-api-0.162.0%2B26.3.jar";
	private const string FabricApiHash = "5ab70908952f1d2346d16b122ca31327f4055db59c279a1bc3c3c581ce359bb541cba15730f55b0727be7c7c4debc4a4412a183c228e0d4dea81c734f7b412ce";
	private const string Profile = "deadcraft";

	public static string Version => typeof(Launcher).Assembly.GetName().Version!.ToString(3);

	public static async Task Install(string? minecraft, string game, bool host)
	{
		bool usual = minecraft == null;
		minecraft ??= Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.ApplicationData), ".minecraft");
		string[] lists = [.. new[] { "launcher_profiles.json", "launcher_profiles_microsoft_store.json" }.Select(f => Path.Combine(minecraft, f)).Where(File.Exists)];
		if (lists.Length == 0) throw new SetupException("Can't find Minecraft: Java Edition. Install its launcher, open it once and sign in, then run this again.");
		// The launcher writes its list when it closes, which would undo ours.
		while (usual && Process.GetProcessesByName("MinecraftLauncher").Concat(Process.GetProcessesByName("Minecraft")).Any())
		{
			if (Console.IsInputRedirected) throw new SetupException("Close the Minecraft launcher, then run this again.");
			Console.WriteLine("Close the Minecraft launcher, then press a key here.");
			Console.ReadKey(true);
		}

		using var web = new HttpClient { Timeout = TimeSpan.FromMinutes(2) };
		web.DefaultRequestHeaders.UserAgent.ParseAdd("deadcraft-setup/" + Version);
		string id = $"fabric-loader-{FabricLoader}-{Minecraft}", versions = Path.Combine(minecraft, "versions", id), json = Path.Combine(versions, id + ".json");
		if (!File.Exists(json))
		{
			string text = await web.GetStringAsync($"https://meta.fabricmc.net/v2/versions/loader/{Minecraft}/{FabricLoader}/profile/json");
			if ((string?)JsonNode.Parse(text)?["id"] != id) throw new SetupException("Fabric's website sent something unexpected. Try again later.");
			Directory.CreateDirectory(versions);
			await File.WriteAllTextAsync(json, text);
		}
		Console.WriteLine($"Fabric {FabricLoader} for Minecraft {Minecraft}: ready.");

		string mods = Path.Combine(game, "mods");
		Directory.CreateDirectory(mods);
		// Who has hosted before keeps hosting, on the same version as the rest.
		host |= Directory.GetFiles(mods, "deadcraft-server-*.jar").Length > 0;
		// Earlier versions of what we put here; mods the player added stay.
		foreach (string old in Directory.GetFiles(mods, "*.jar").Where(f => Path.GetFileName(f) is var n && (n.StartsWith("deadcraft-client") || n.StartsWith("deadcraft-server"))))
		{
			try { File.Delete(old); }
			catch (IOException) { throw new SetupException("Close Minecraft, then run this again."); }
		}
		if (!Directory.GetFiles(mods, "fabric-api-*.jar").Any())
		{
			byte[] api = await web.GetByteArrayAsync(FabricApi);
			if (Convert.ToHexStringLower(SHA512.HashData(api)) != FabricApiHash) throw new SetupException("The Fabric API download was damaged. Run this again.");
			await File.WriteAllBytesAsync(Path.Combine(mods, "fabric-api-0.162.0+26.3.jar"), api);
		}
		Unpack("deadcraft-client.jar", Path.Combine(mods, $"deadcraft-client-{Version}.jar"));
		if (host) Unpack("deadcraft-server.jar", Path.Combine(mods, $"deadcraft-server-{Version}.jar"));
		Console.WriteLine($"Deadcraft {Version}{(host ? " (with hosting)" : "")}: installed in {game}");

		foreach (string list in lists) AddProfile(list, id, game);
	}

	private static void AddProfile(string list, string version, string game)
	{
		var root = JsonNode.Parse(File.ReadAllText(list)) as JsonObject ?? throw new SetupException($"Can't read {list}. Open the Minecraft launcher once, close it, and run this again.");
		if (root["profiles"] is not JsonObject profiles) root["profiles"] = profiles = [];
		string now = DateTime.UtcNow.ToString("yyyy-MM-dd'T'HH:mm:ss.fff'Z'");
		var mine = profiles[Profile] as JsonObject;
		if (mine == null) profiles[Profile] = mine = new JsonObject { ["created"] = now, ["icon"] = "Diamond_Sword", ["javaArgs"] = "-Xmx4G --enable-native-access=ALL-UNNAMED" };
		mine["name"] = "Deadcraft";
		mine["type"] = "custom";
		mine["gameDir"] = game;
		mine["lastVersionId"] = version;
		mine["lastUsed"] = now;  // the launcher offers the last used one first
		// Written whole before it takes the old one's place, which is kept beside it.
		string next = list + ".deadcraft-new";
		File.WriteAllText(next, root.ToJsonString(new JsonSerializerOptions { WriteIndented = true }));
		File.Replace(next, list, list + ".before-deadcraft");
	}

	public static void Unpack(string resource, string file)
	{
		using var from = Assembly.GetExecutingAssembly().GetManifestResourceStream(resource) ?? throw new SetupException($"This Setup was built without {resource}.");
		using var to = File.Create(file);
		from.CopyTo(to);
	}
}
