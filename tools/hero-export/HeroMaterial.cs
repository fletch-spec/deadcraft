using System.Numerics;
using System.Text.Json.Nodes;
using SharpGLTF.Schema2;
using SkiaSharp;
using ValveResourceFormat.IO;
using Material = SharpGLTF.Schema2.Material;

namespace Deadcraft.HeroExport;

/// <summary>
/// One of a hero's materials, worked out here as far as it can be, so the client has little left to do: Deadlock's
/// pbr.vfx, simplified (its steps are known from Source 2 Viewer's citadel/pbr shader). The texture is the material's
/// colour with its colour correction, tint and (partly) ambient occlusion applied; the glow is its self illumination.
/// </summary>
internal sealed record HeroMaterial(string Name, string Texture, string Normal, string Glow, bool Additive, float Cutoff, float AnglePower, float Rim, Vector2 Scroll)
{
	/// <summary>The longest side of a colour texture, and of normal maps and glow, which need less.</summary>
	private const int ColourMax = 1024, DetailMax = 512;
	/// <summary>Deadlock darkens only indirect light by the occlusion; Minecraft has one light, so it gets a part of it.</summary>
	private const float OcclusionStrength = 0.5f;
	/// <summary>Deadlock's glows go up to 10; past this they are toned down as its screen shows them.</summary>
	private const float BrightestGlow = 1.6f;
	/// <summary>How much of its colour a part that shines all over (Celeste's horn) adds; more would hide its shape.</summary>
	private const float WholeGlow = 0.3f;
	/// <summary>What the client cuts out where a material doesn't say, as Minecraft does.</summary>
	private const float DefaultCutoff = 0.1f;

	// How bright each colour looks (Rec. 709), as Deadlock's colour correction has it.
	private static readonly Vector3 Luminance = Vector3.Normalize(new Vector3(0.2126f, 0.7152f, 0.0722f));
	private static readonly float[] Linear = [.. Enumerable.Range(0, 256).Select(i => ToLinear(i / 255f))];

	public static HeroMaterial Make(Material? material, string name, string dir, string stem, GameFileLoader loader)
	{
		var plain = new HeroMaterial(name, "", "", "", false, DefaultCutoff, 0, 0, Vector2.Zero);
		using var painted = Image(material, "BaseColor", ColourMax);
		if (material == null || painted == null) return plain;
		var vmat = new Vmat(material.Extras?["vmat"] ?? material.Extras);
		using var occlusion = Image(material, "Occlusion", ColourMax);
		using var tintMask = vmat.Colour("g_vColorTint1", Vector3.One) == Vector3.One || !vmat.Flag("g_bMaskColorTint1") ? null
			: Load(loader, vmat.Texture("g_tTintMaskRimLightMask") ?? vmat.Texture("g_tTintMask"));
		bool glows = vmat.Flag("F_SELF_ILLUM") && vmat.Number("g_flSelfIllumScale1", 0) > 0;
		using var glowMask = glows ? Image(material, "Emissive", ColourMax) : null;
		// Some materials (Haze's and Wraith's guns) are one plain colour, and all their detail is in the other textures.
		var finest = new[] { painted, occlusion, glowMask }.OfType<SKBitmap>().MaxBy(b => b.Width * b.Height)!;
		int w = finest.Width, h = finest.Height;
		using var colour = painted.Width == w && painted.Height == h ? painted.Copy()
			: painted.Resize(new SKImageInfo(w, h, painted.ColorType, painted.AlphaType), new SKSamplingOptions(SKFilterMode.Linear));
		bool additive = vmat.Flag("F_ADDITIVE_BLEND"), cutout = vmat.Flag("F_ALPHA_TEST");

		var pixels = colour.Pixels;
		var average = Vector3.Zero;
		foreach (var p in pixels) average += ToLinear(p);
		average /= pixels.Length;
		var csb = vmat.Vector("g_vAlbedoContrastSaturationBrightness1", Vector3.One);
		var tint = ToLinear(vmat.Colour("g_vColorTint1", Vector3.One));
		if ((int)vmat.Number("g_nTextureColorTintMode1", 0) == 2) tint *= 2;
		var glowTint = ToLinear(vmat.Colour("g_vSelfIllumTint1", Vector3.One));
		float glowScale = vmat.Number("g_flSelfIllumScale1", 0), glowAlbedo = vmat.Number("g_flSelfIllumAlbedoFactor1", 1);
		bool wholeGlow = glows && !additive && glowScale > 1 && (glowMask == null || glowMask.Width * glowMask.Height == 1);
		var glowPixels = glows && !additive ? new SKColor[pixels.Length] : null;
		for (int i = 0; i < pixels.Length; i++)
		{
			int x = i % w, y = i / w;
			var c = average + (ToLinear(pixels[i]) - average) * csb.X;
			c *= csb.Z;
			// Saturation scales what is left of a colour once the grey as bright as it is taken out.
			var grey = new Vector3(Vector3.Dot(c * Luminance, Luminance));
			c = Vector3.Max(Vector3.Zero, grey + (c - grey) * csb.Y);
			c = Vector3.Lerp(c, c * tint, tintMask == null ? 1 : At(tintMask, x, y, w, h).Red / 255f);
			float mask = glows ? glowMask == null ? 1 : At(glowMask, x, y, w, h).Red / 255f : 0;
			// Self illumination takes the colour's place as well as shining.
			var lit = Vector3.Lerp(glowTint, glowTint * c, glowAlbedo);
			c = Vector3.Lerp(c, lit, mask * Math.Clamp(glowScale, 0, 1));
			var shine = (glowScale > BrightestGlow ? OnScreen(c, glowScale) : c * glowScale) * mask;
			if (wholeGlow)
			{
				c = OnScreen(c, glowScale);
				shine = c * WholeGlow;
			}
			if (glowPixels != null) glowPixels[i] = ToColour(shine, 255);
			if (additive) c = glows ? shine : c;
			float shade = occlusion == null || additive ? 1 : 1 - OcclusionStrength * (1 - At(occlusion, x, y, w, h).Red / 255f);
			var o = ToColour(c, cutout ? pixels[i].Alpha : (byte)255);
			pixels[i] = new SKColor((byte)(o.Red * shade), (byte)(o.Green * shade), (byte)(o.Blue * shade), o.Alpha);
		}

		string Save(SKColor[] data, string kind, int max)
		{
			using var image = new SKBitmap(new SKImageInfo(w, h, SKColorType.Rgba8888, SKAlphaType.Unpremul));
			image.Pixels = data;
			return Write(image, kind, max);
		}
		string Write(SKBitmap image, string kind, int max)
		{
			using var small = Fit(image, max);
			using var png = small.Encode(SKEncodedImageFormat.Png, 100);
			string file = $"{stem}_{name}{kind}.png";
			File.WriteAllBytes(Path.Combine(dir, file), png.ToArray());
			return file;
		}

		using var normal = Image(material, "Normal", DetailMax);
		return plain with
		{
			Texture = Save(pixels, "", ColourMax),
			// Most of Deadlock's heroes have flat ones: their relief is modelled.
			Normal = normal != null && normal.Pixels.Any(p => Math.Abs(p.Red - 128) > 4 || Math.Abs(p.Green - 128) > 4) ? Write(normal, "_normal", DetailMax) : "",
			Glow = glowPixels != null && glowPixels.Any(p => p.Red > 8 || p.Green > 8 || p.Blue > 8) ? Save(glowPixels, "_glow", DetailMax) : "",
			Additive = additive,
			Cutoff = cutout ? vmat.Number("g_flAlphaTestReference1", 0.5f) : DefaultCutoff,
			AnglePower = cutout || additive ? vmat.Number("g_flAlphaAnglePower1", 0) : 0,
			// Where it isn't the same all over, a texture has it instead; Deadlock's are mostly about this.
			Rim = additive ? 0 : vmat.Vector("TextureRimLightMask1", new Vector3(0.4f)).X,
			Scroll = new Vector2(vmat.Vector("g_vAlbedoScrollSpeed1", Vector3.Zero).X, vmat.Vector("g_vAlbedoScrollSpeed1", Vector3.Zero).Y),
		};
	}

	/// <summary>A colour many times brighter than white: it goes paler, as orange fire turns yellow, instead of clipping.</summary>
	private static Vector3 OnScreen(Vector3 c, float scale) =>
		new(1 - MathF.Exp(-c.X * scale / 3), 1 - MathF.Exp(-c.Y * scale / 3), 1 - MathF.Exp(-c.Z * scale / 3));

	private static SKBitmap? Image(Material? material, string channel, int max)
	{
		var image = material?.FindChannel(channel)?.Texture?.PrimaryImage;
		if (image == null) return null;
		using var data = SKData.CreateCopy(image.Content.Content.ToArray());
		using var codec = SKCodec.Create(data);
		if (codec == null) return null;
		// Not premultiplied, or a colour under transparent parts is lost.
		using var full = SKBitmap.Decode(codec, new SKImageInfo(codec.Info.Width, codec.Info.Height, SKColorType.Rgba8888, SKAlphaType.Unpremul));
		return full == null ? null : Fit(full, max);
	}

	private static SKBitmap Fit(SKBitmap image, int max)
	{
		float s = (float)max / Math.Max(image.Width, image.Height);
		if (s >= 1) return image.Copy();
		return image.Resize(new SKImageInfo(Math.Max(1, (int)(image.Width * s)), Math.Max(1, (int)(image.Height * s)), image.ColorType, image.AlphaType),
			new SKSamplingOptions(SKFilterMode.Linear, SKMipmapMode.Linear));
	}

	private static SKBitmap? Load(GameFileLoader loader, string? path)
	{
		if (path == null) return null;
		using var resource = loader.LoadFileCompiled(path);
		return resource?.DataBlock is ValveResourceFormat.ResourceTypes.Texture texture ? texture.GenerateBitmap() : null;
	}

	/// <summary>The pixel of an image of another size at the same place as (x, y) of a w by h one.</summary>
	private static SKColor At(SKBitmap image, int x, int y, int w, int h) => image.GetPixel(x * image.Width / w, y * image.Height / h);

	private static float ToLinear(float c) => c <= 0.04045f ? c / 12.92f : MathF.Pow((c + 0.055f) / 1.055f, 2.4f);

	private static Vector3 ToLinear(Vector3 c) => new(ToLinear(c.X), ToLinear(c.Y), ToLinear(c.Z));

	private static Vector3 ToLinear(SKColor c) => new(Linear[c.Red], Linear[c.Green], Linear[c.Blue]);

	private static SKColor ToColour(Vector3 c, byte alpha)
	{
		static byte One(float c) => (byte)Math.Round(255 * Math.Clamp(c <= 0.0031308f ? c * 12.92f : 1.055f * MathF.Pow(c, 1 / 2.4f) - 0.055f, 0, 1));
		return new SKColor(One(c.X), One(c.Y), One(c.Z), alpha);
	}

	/// <summary>The material's settings, as Source 2 Viewer leaves them in the .glb.</summary>
	private sealed class Vmat(JsonNode? root)
	{
		public bool Flag(string name) => root?["IntParams"]?[name]?.GetValue<double>() is > 0;

		public float Number(string name, float otherwise) =>
			(float)(root?["FloatParams"]?[name]?.GetValue<double>() ?? root?["IntParams"]?[name]?.GetValue<double>() ?? otherwise);

		public Vector3 Vector(string name, Vector3 otherwise) => root?["VectorParams"]?[name] is JsonArray { Count: >= 3 } a
			? new Vector3((float)a[0]!.GetValue<double>(), (float)a[1]!.GetValue<double>(), (float)a[2]!.GetValue<double>()) : otherwise;

		public Vector3 Colour(string name, Vector3 otherwise) => Vector(name, otherwise);

		public string? Texture(string name) => root?["TextureParams"]?[name]?.GetValue<string>();
	}
}
