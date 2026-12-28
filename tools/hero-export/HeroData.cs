using System.Globalization;
using System.Text.Json;
using System.Text.Json.Nodes;
using ValveKeyValue;

namespace Deadcraft.HeroExport;

/// <summary>
/// Writes what the client needs to know about a hero beyond the model, <c>&lt;hero&gt;.json</c> (read by
/// fabric-client's HeroData): the gun's numbers and the signature abilities' timings, from the installed
/// game's heroes.vdata and abilities.vdata (so they follow Deadlock's patches), and which of the hero's own
/// clips stand in for the shared ones and play for each ability (the tables below).
/// </summary>
internal static class HeroData
{
	public const int Version = 1;

	/// <summary>The six heroes of the first release: internal names, as in heroes.vdata's hero_*.</summary>
	public static readonly string[] Heroes = ["unicorn", "haze", "inferno", "atlas", "gigawatt", "wraith"];

	/// <summary>
	/// The clips an ability plays. <c>Clip</c> alone is a one-shot cast. With <c>Loop</c> or <c>Until</c> it is held:
	/// the clip, then the loop until <c>Until</c> ("channel": while Deadlock's ability channels, "time": the
	/// ability's duration, "ground": landing), then <c>End</c> (<c>AirEnd</c> off the ground).
	/// <c>WholeBody</c>: the legs play it too, moving or in the air (the ability moves the hero itself).
	/// <c>From</c>, <c>Rate</c> and <c>FastUntil</c> pace the cast to Deadlock's, tuned by eye for Celeste.
	/// </summary>
	public sealed record AbilityClips(string Clip, string? Loop = null, string? End = null, string? AirEnd = null, string? Until = null,
		string? Aim = null, bool WholeBody = false, float From = 0, float Rate = 1, float FastUntil = -1);

	/// <summary>By ability name; one that isn't here plays nothing (a passive, or no clip of its own).</summary>
	public static readonly Dictionary<string, AbilityClips> Abilities = new()
	{
		// Celeste
		["ability_unicorn_radiantblast"] = new("ability_unicorn_radiant_blast", From: 0.35f, Rate: 2, FastUntil: 0.95f),
		["ability_unicorn_prismaticguard"] = new("ability_unicorn_prismaticguard"),
		["ability_unicorn_luminousstrike"] = new("throw"),
		["ability_unicorn_dazzlingorb"] = new("ability_unicorn_dazzlingorb_start", "ability_unicorn_dazzlingorb_loop", "ability_unicorn_dazzlingorb_end",
			"ability_unicorn_dazzlingorb_inair_end", "channel", "aim_dazzling_orb", Rate: 1.4f, FastUntil: 0.5f),
		// Haze
		["ability_sleep_dagger"] = new("ability_sleep_dagger"),
		["ability_smoke_bomb"] = new("cast_start"),
		["ability_bullet_flurry"] = new("ability_bullet_flurry_intro", "ability_bullet_flurry", Until: "time"),
		// Infernus
		["ability_incendiary_projectile"] = new("incendiary_napalm_throw"),
		["ability_flame_dash"] = new("ability_flame_dash_intro", "ability_flame_dash", Until: "time"),
		["ability_fire_bomb"] = new("cast_start"),
		// Abrams
		["citadel_ability_bull_charge"] = new("ability_charge", "ability_charge", "ability_charge_post_hit", Until: "time", WholeBody: true),
		["citadel_ability_bull_leap"] = new("ability_leap_upwards", "ability_leap_hover_loop", "ability_leap_impact", Until: "ground", WholeBody: true),
		// Seven
		["citadel_ability_lightning_ball"] = new("ability_lightning_ball"),
		["citadel_ability_static_charge"] = new("static_charge_upper_body"),
		["ability_power_surge"] = new("ability_power_surge"),
		["citadel_ability_storm_cloud"] = new("ability_storm_cloud_start", "ability_storm_cloud_loop", "ability_storm_cloud_end", Until: "channel", WholeBody: true),
		// Wraith
		["citadel_ability_card_toss"] = new("ability_card_trick"),
		["citadel_ability_projectmind"] = new("ability_project_mind"),
		["citadel_ability_wraith_rapidfire"] = new("ability_full_auto"),
		["citadel_ability_psychic_lift"] = new("ability_telekinesis", Until: "channel"),
	};

	private static readonly string[] Directions = ["n", "ne", "e", "se", "s", "sw", "w", "nw"];

	/// <summary>
	/// What stands in for a shared clip the hero lacks, best first. The clips' names are Celeste's; the older
	/// heroes have fewer (one shooting clip for every posture, one reload).
	/// </summary>
	public static readonly (string Clip, string[] StandIns)[] StandIns =
	[
		("out_of_combat_stand_idle", ["weapon_stand_idle"]),
		("out_of_combat_crouch_idle", ["weapon_crouch_idle"]),
		.. Directions.Select(d => ("out_of_combat_run_" + d, new[] { "weapon_run_" + d })),
		.. Directions.Select(d => ("out_of_combat_crouch_run_" + d, new[] { "weapon_crouch_run_" + d })),
		("jump_air", ["jump_ground"]),
		("in_air_apex", ["in_air_loop_apex"]),
		("in_air_loop_down", ["jump_in_air_loop"]),
		("landing_impact_idle", ["jump_landing"]),
		("melee_quick_in_air_1", ["melee_quick_1"]),
		("melee_quick_in_air_2", ["melee_quick_2"]),
		("parry_inair", ["parry"]),
		("shoot_idle_start", ["shoot_idle", "shoot_idle_r"]),
		("shoot_idle_loop", ["shoot_idle", "shoot_idle_r"]),
		("shoot_crouch_start", ["shoot_crouch_idle", "shoot_idle", "shoot_idle_r"]),
		("shoot_crouch_loop", ["shoot_crouch_idle", "shoot_idle", "shoot_idle_r"]),
		("reload_idle", ["reload_idle_round"]),
		("reload_run", ["reload_idle", "reload_idle_round"]),
		("reload_crouch_idle", ["reload_idle", "reload_idle_round"]),
		("reload_in_air_quick", ["reload_in_air", "reload_idle", "reload_idle_round"]),
		("reload_slide_quick", ["reload_slide", "reload_idle", "reload_idle_round"]),
		("aim_out_of_combat_idle", ["aim_weapon_idle"]),
		("aim_out_of_combat_idle_up", ["aim_weapon_idle_up"]),
		("aim_out_of_combat_idle_down", ["aim_weapon_idle_down"]),
		("aim_weapon_run", ["aim_weapon_idle"]),
		("aim_weapon_run_up", ["aim_weapon_idle_up"]),
		("aim_weapon_run_down", ["aim_weapon_idle_down"]),
		("aim_weapon_crouch", ["aim_weapon_idle"]),
		("aim_weapon_crouch_up", ["aim_weapon_idle_up"]),
		("aim_weapon_crouch_down", ["aim_weapon_idle_down"]),
		("aim_weapon_slide", ["aim_weapon_idle"]),
		("aim_weapon_slide_up", ["aim_weapon_idle_up"]),
		("aim_weapon_slide_down", ["aim_weapon_idle_down"]),
	];

	/// <summary>Whether a stand-in for <paramref name="clip"/> loops: aim poses and falling do.</summary>
	public static bool Loops(string clip) => clip.StartsWith("aim_", StringComparison.Ordinal) || clip.Contains("_loop_") || clip == "in_air_apex";

	/// <summary>Every clip the abilities play, for the model pack, with whether it loops.</summary>
	public static IEnumerable<(string Name, bool Loop)> AbilityClipNames()
	{
		foreach (var a in Abilities.Values)
		{
			if (a.Loop != a.Clip) yield return (a.Clip, false);
			if (a.Loop != null) yield return (a.Loop, true);
			if (a.End != null) yield return (a.End, false);
			if (a.AirEnd != null) yield return (a.AirEnd, false);
		}
	}

	/// <param name="packed">The clips in the hero's model pack.</param>
	public static void Write(KVObject heroes, KVObject abilities, string hero, IReadOnlySet<string> packed, string outPath)
	{
		if (!heroes.TryGetValue("hero_" + hero, out var data) || !data.TryGetValue("m_mapBoundAbilities", out var bound))
			throw new InvalidOperationException($"no hero_{hero} abilities in heroes.vdata");

		string weaponName = (string)bound["ESlot_Weapon_Primary"];
		var weapon = abilities[weaponName];
		var gun = weapon["m_mapWeaponInfos"]["primary"];
		var weaponJson = new JsonObject
		{
			["name"] = weaponName,
			["bulletSpeed"] = Number(gun, "m_flBulletSpeed"),
			["gravityScale"] = Number(gun, "m_flBulletGravityScale"),
			["lifetime"] = Number(gun, "m_flBulletLifetime"),
			["radius"] = Number(gun, "m_flBulletRadius"),
			["damage"] = Number(gun, "m_flBulletDamage"),
			["pellets"] = Number(gun, "m_iBullets"),
			["spread"] = Number(gun, "m_Spread"),
			["cycleTime"] = Number(gun, "m_flCycleTime"),
			["burst"] = Number(gun, "m_iBurstShotCount"),
			["burstCycleTime"] = Number(gun, "m_flIntraBurstCycleTime"),
			["magazine"] = Number(gun, "m_iClipSize"),
			["reloadTime"] = Number(gun, "m_reloadDuration"),
			["reloadsSingly"] = gun.TryGetValue("m_bReloadSingleBullets", out var single) && Value(single) != 0,
			["falloffStart"] = Number(gun, "m_flDamageFalloffStartRange"),
			["falloffEnd"] = Number(gun, "m_flDamageFalloffEndRange"),
			["falloffEndScale"] = Number(gun, "m_flDamageFalloffEndScale"),
		};
		if (weapon.TryGetValue("m_flRicochetConeAngle", out var cone))
		{
			weaponJson["ricochet"] = new JsonObject
			{
				["coneAngle"] = Value(cone),
				["minKeep"] = Number(weapon, "m_flRicochetDotMinDampening"),
				["damageScale"] = Number(weapon, "m_flRicochetDamageScale"),
			};
		}

		var signatures = new JsonArray();
		for (int slot = 1; slot <= 4; slot++)
		{
			string name = (string)bound["ESlot_Signature_" + slot];
			var ability = abilities[name];
			string activation = ability.TryGetValue("m_eAbilityActivation", out var act) ? (string)act : "";
			var json = new JsonObject
			{
				["name"] = name,
				// "press": casts as its button goes down; "event": aims first, or casts on a later click; "passive".
				["cast"] = activation.EndsWith("_PASSIVE", StringComparison.Ordinal) ? "passive"
					: activation.EndsWith("_INSTANT_CAST", StringComparison.Ordinal) ? "press" : "event",
				["castDelay"] = Property(ability, "AbilityCastDelay"),
				["duration"] = Property(ability, "AbilityDuration"),
				["channelTime"] = Property(ability, "AbilityChannelTime"),
			};
			if (Abilities.TryGetValue(name, out var clips))
			{
				json["clip"] = Packed(clips.Clip);
				if (clips.Loop != null) json["loop"] = Packed(clips.Loop);
				if (clips.End != null) json["end"] = Packed(clips.End);
				if (clips.AirEnd != null) json["airEnd"] = Packed(clips.AirEnd);
				if (clips.Until != null) json["until"] = clips.Until;
				if (clips.Aim != null) json["aim"] = Packed(clips.Aim);
				if (clips.WholeBody) json["wholeBody"] = true;
				if (clips.FastUntil >= 0)
				{
					json["from"] = Round(clips.From);
					json["rate"] = Round(clips.Rate);
					json["fastUntil"] = Round(clips.FastUntil);
				}
			}
			signatures.Add(json);

			string Packed(string clip) => packed.Contains(clip) ? clip
				: throw new InvalidOperationException($"{name}: the hero has no clip \"{clip}\" (renamed by a Deadlock patch? See HeroData.Abilities)");
		}

		var standIns = new JsonObject();
		foreach (var (clip, options) in StandIns)
		{
			if (packed.Contains(clip)) continue;
			string? found = options.FirstOrDefault(packed.Contains);
			if (found != null) standIns[clip] = found;
			else Console.Error.WriteLine($"data: nothing stands in for {clip}");
		}

		var root = new JsonObject
		{
			["version"] = Version,
			["hero"] = hero,
			// The model attachment bullets are drawn from: Celeste's wand fires from its top.
			["muzzle"] = hero == "unicorn" ? "weapon_top_fx" : "muzzle_fx",
			["weapon"] = weaponJson,
			["abilities"] = signatures,
			["standIns"] = standIns,
		};
		File.WriteAllText(outPath, root.ToJsonString(new JsonSerializerOptions { WriteIndented = true }) + "\n");
		Console.WriteLine($"wrote {outPath}");
	}

	private static double Number(KVObject node, string key) =>
		node.TryGetValue(key, out var value) ? Value(value) : throw new InvalidOperationException($"no {key} in abilities.vdata (renamed by a Deadlock patch?)");

	private static double Property(KVObject ability, string name) =>
		ability.TryGetValue("m_mapAbilityProperties", out var all) && all.TryGetValue(name, out var property) && property.TryGetValue("m_strValue", out var value) ? Value(value) : 0;

	/// <summary>A number that may be stored as text, with a unit ("12m") or as a boolean.</summary>
	private static double Value(KVObject value)
	{
		string text = value.ToString(CultureInfo.InvariantCulture)!;
		if (bool.TryParse(text, out bool flag)) return flag ? 1 : 0;
		return Round(double.Parse(text.TrimEnd('m', 's'), NumberStyles.Float, CultureInfo.InvariantCulture));
	}

	private static double Round(double x) => Math.Round(x, 5);
}
