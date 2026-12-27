using System.Runtime.InteropServices;

namespace Deadcraft.HeroExport;

/// <summary>Decodes MP3 (what Deadlock keeps its sounds as) and WAV with Windows' own decoder, Media Foundation.</summary>
internal static unsafe partial class AudioDecoder
{
	public const int Rate = 44100;
	/// <summary>Quieter than this (of 32767) at either end is cut off: MP3 puts some 30 ms of silence in front, which a jump would lag by.</summary>
	private const int Silence = 24;
	private const uint FirstAudio = 0xFFFFFFFD;

	private static readonly Guid MajorType = new("48eba18e-f8c9-4687-bf11-0a74c9f96a8f"), SubType = new("f7e34c9a-42e8-4714-b74b-cb29d72c35e5");
	private static readonly Guid Audio = new("73647561-0000-0010-8000-00AA00389B71"), Pcm = new("00000001-0000-0010-8000-00AA00389B71");
	private static readonly Guid Channels = new("37e48bf5-645e-4c5b-89de-ada9e29b696a"), PerSecond = new("5faeeae7-0290-4c31-9e8a-c534f68d9dba");
	private static bool started;

	[LibraryImport("mfplat.dll")]
	private static partial int MFStartup(uint version, uint flags);

	[LibraryImport("mfplat.dll")]
	private static partial int MFCreateMediaType(out nint type);

	[LibraryImport("mfreadwrite.dll", StringMarshalling = StringMarshalling.Utf16)]
	private static partial int MFCreateSourceReaderFromURL(string url, nint attributes, out nint reader);

	private static void Check(int result) => Marshal.ThrowExceptionForHR(result);

	/// <summary>The function in this place of a COM object's table.</summary>
	private static nint Method(nint o, int index) => ((nint*)*(nint*)o)[index];

	private static void Release(nint o)
	{
		if (o != 0) Marshal.Release(o);
	}

	public static short[] Mono(byte[] file, string extension)
	{
		if (!started) Check(MFStartup(0x20070, 1));
		started = true;
		string path = Path.Combine(Path.GetTempPath(), $"deadcraft-{Guid.NewGuid():N}{extension}");
		File.WriteAllBytes(path, file);
		nint reader = 0, type = 0;
		try
		{
			Check(MFCreateSourceReaderFromURL(path, 0, out reader));
			Check(MFCreateMediaType(out type));
			SetGuid(type, MajorType, Audio);
			SetGuid(type, SubType, Pcm);
			Check(((delegate* unmanaged<nint, uint, nint, nint, int>)Method(reader, 7))(reader, FirstAudio, 0, type));
			nint actual;
			Check(((delegate* unmanaged<nint, uint, nint*, int>)Method(reader, 6))(reader, FirstAudio, &actual));
			int channels = (int)GetNumber(actual, Channels), rate = (int)GetNumber(actual, PerSecond);
			Release(actual);

			var samples = new List<short>();
			while (true)
			{
				uint which, flags;
				long time;
				nint sample;
				Check(((delegate* unmanaged<nint, uint, uint, uint*, uint*, long*, nint*, int>)Method(reader, 9))(reader, FirstAudio, 0, &which, &flags, &time, &sample));
				if (sample != 0)
				{
					nint buffer;
					Check(((delegate* unmanaged<nint, nint*, int>)Method(sample, 41))(sample, &buffer));
					short* data;
					uint length;
					Check(((delegate* unmanaged<nint, short**, uint*, uint*, int>)Method(buffer, 3))(buffer, &data, null, &length));
					for (int i = 0; i + channels <= length / 2; i += channels)
					{
						int sum = 0;
						for (int c = 0; c < channels; c++) sum += data[i + c];
						samples.Add((short)(sum / channels));
					}
					((delegate* unmanaged<nint, int>)Method(buffer, 4))(buffer);
					Release(buffer);
					Release(sample);
				}
				if ((flags & 2) != 0) break;  // the end
			}
			return Trimmed(rate == Rate ? samples : Resampled(samples, rate));
		}
		finally
		{
			Release(type);
			Release(reader);
			File.Delete(path);
		}
	}

	private static void SetGuid(nint o, Guid key, Guid value) => Check(((delegate* unmanaged<nint, Guid*, Guid*, int>)Method(o, 24))(o, &key, &value));

	private static uint GetNumber(nint o, Guid key)
	{
		uint value;
		Check(((delegate* unmanaged<nint, Guid*, uint*, int>)Method(o, 7))(o, &key, &value));
		return value;
	}

	private static List<short> Resampled(List<short> from, int rate)
	{
		var to = new List<short>();
		for (double at = 0; at < from.Count - 1; at += rate / (double)Rate)
		{
			int i = (int)at;
			to.Add((short)(from[i] + (from[i + 1] - from[i]) * (at - i)));
		}
		return to;
	}

	private static short[] Trimmed(List<short> samples)
	{
		int first = samples.FindIndex(s => Math.Abs((int)s) > Silence), last = samples.FindLastIndex(s => Math.Abs((int)s) > Silence);
		return first < 0 ? new short[1] : samples.GetRange(first, last - first + 1).ToArray();
	}
}
