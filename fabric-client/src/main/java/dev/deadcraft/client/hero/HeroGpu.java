package dev.deadcraft.client.hero;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.BindGroupLayout;
import com.mojang.renderpearl.api.pipeline.BlendFunction;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.DepthStencilState;
import com.mojang.renderpearl.api.pipeline.IndexType;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.pipeline.UniformType;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.vertex.VertexFormat;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BindGroupLayouts;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.LightCoordsUtil;
import org.joml.Matrix4f;

/**
 * Heroes skinned on the graphics card. A model's mesh is uploaded once ({@link Mesh}) and shared by everyone
 * playing that hero; each hero on screen ({@link Instance}) sends only its joints' matrices, about 16 KB a
 * frame, in a texel buffer: Celeste's 341 joints are more than the 16 KB every card allows a uniform block.
 *
 * <p>Drawn inside the level's own solid pass, right after Minecraft's solid entities ({@code LevelRendererMixin}),
 * lit and fogged as Minecraft's entity shader does, so water, fog, light and the effects drawn later all treat a hero as
 * they would any entity. Render thread only. If anything fails, {@link #working} turns false for good and
 * {@link HeroRenderer} goes back to skinning on the CPU.
 */
final class HeroGpu {
	/** The HeroPose block, and a joint's 3x4 matrix. */
	private static final int POSE_BYTES = 96, JOINT_BYTES = 48;
	private static final VertexFormat FORMAT = VertexFormat.builder(0)
		.addAttribute("Position", GpuFormat.RGB32_FLOAT)
		.addAttribute("Normal", GpuFormat.RGB32_FLOAT)
		.addAttribute("UV0", GpuFormat.RG32_FLOAT)
		.addAttribute("Color", GpuFormat.RGBA8_UNORM)
		.addAttribute("JointIndex", GpuFormat.RGBA16_UINT)
		.addAttribute("JointIndex2", GpuFormat.RGBA16_UINT)
		.addAttribute("JointWeight", GpuFormat.RGBA32_FLOAT)
		.addAttribute("JointWeight2", GpuFormat.RGBA32_FLOAT)
		.build();
	private static final int VERTEX_BYTES = 84, PART_BYTES = 32;

	private static RenderPipeline solid, additive;
	private static final Identifier FLAT = Identifier.fromNamespaceAndPath("deadcraft", "hero/flat"), DARK = Identifier.fromNamespaceAndPath("deadcraft", "hero/dark");
	private static boolean plain;
	private static boolean broken;
	private static final List<Instance> queue = new ArrayList<>();
	private static long drawNanos;

	private HeroGpu() {}

	/** For the test against {@link HeroCpu}, which has none of them: draws without relief, glow and light on the edges. */
	static void drawPlain(boolean on) {
		if (on) {
			var textures = Minecraft.getInstance().getTextureManager();
			textures.register(FLAT, HeroTexture.pixel("flat", 0xFF8080FF));
			textures.register(DARK, HeroTexture.pixel("dark", 0xFF000000));
		}
		plain = on;
	}

	static boolean working() {
		return !broken;
	}

	static void fail(String doing, Throwable t) {
		broken = true;
		queue.clear();
		HeroRenderer.LOG.error("Deadcraft: drawing heroes on the graphics card failed ({}); using the CPU from now on", doing, t);
	}

	/** Time spent recording draws since the last call. */
	static long takeDrawNanos() {
		long n = drawNanos;
		drawNanos = 0;
		return n;
	}

	/** A material's textures. */
	record Look(Identifier colour, Identifier relief, Identifier glow) {}

	private record Part(Look look, boolean additive, GpuBuffer settings, int firstIndex, int count) {}

	/** One hero model on the graphics card. */
	static final class Mesh implements AutoCloseable {
		private final HeroModel model;
		private final GpuBuffer vertices, indices;
		private final List<Part> parts = new ArrayList<>();

		/** {@code looks}: one for each of the model's materials. */
		Mesh(HeroModel model, Look[] looks) {
			if (FORMAT.getVertexSize() != VERTEX_BYTES) throw new IllegalStateException("hero vertex size " + FORMAT.getVertexSize());
			this.model = model;
			var device = RenderSystem.getDevice();
			vertices = device.createBuffer(() -> "deadcraft hero vertices", GpuBuffer.USAGE_VERTEX, vertexBytes(model));
			int count = 0;
			for (int i = 0; i < looks.length; i++) {
				var m = model.materials.get(i);
				int n = m.indices().length;
				if (n > 0) {
					ByteBuffer settings = ByteBuffer.allocateDirect(PART_BYTES).order(ByteOrder.nativeOrder());
					settings.putFloat(m.cutoff()).putFloat(m.anglePower()).putFloat(m.relief().isEmpty() ? 0 : 1).putFloat(m.rim())
						.putFloat(m.scrollU()).putFloat(m.scrollV()).putFloat(0).putFloat(0);
					parts.add(new Part(looks[i], m.additive(), device.createBuffer(() -> "deadcraft hero material", GpuBuffer.USAGE_UNIFORM, settings.flip()), count, n));
				}
				count += n;
			}
			ByteBuffer ib = ByteBuffer.allocateDirect(count * 4).order(ByteOrder.nativeOrder());
			for (var m : model.materials) for (int i : m.indices()) ib.putInt(i);
			indices = device.createBuffer(() -> "deadcraft hero indices", GpuBuffer.USAGE_INDEX, ib.flip());
		}

		@Override
		public void close() {
			vertices.close();
			indices.close();
			for (Part part : parts) part.settings.close();
		}
	}

	static ByteBuffer vertexBytes(HeroModel m) {
		ByteBuffer b = ByteBuffer.allocateDirect(m.vertexCount() * VERTEX_BYTES).order(ByteOrder.nativeOrder());
		for (int v = 0, nv = m.vertexCount(); v < nv; v++) {
			for (int k = 0; k < 3; k++) b.putFloat(m.positions[v * 3 + k]);
			for (int k = 0; k < 3; k++) b.putFloat(m.normals[v * 3 + k]);
			b.putFloat(m.uvs[v * 2]).putFloat(m.uvs[v * 2 + 1]);
			int rgba = m.colours[v];
			b.put((byte) (rgba >>> 24)).put((byte) (rgba >>> 16)).put((byte) (rgba >>> 8)).put((byte) rgba);
			for (int k = 0; k < HeroModel.INFLUENCES; k++) b.putShort((short) m.joints[v * HeroModel.INFLUENCES + k]);
			for (int k = 0; k < HeroModel.INFLUENCES; k++) b.putFloat(Math.max(0, m.weights[v * HeroModel.INFLUENCES + k]));
		}
		return b.flip();
	}

	/** One hero on screen: its pose on the graphics card. */
	static final class Instance implements AutoCloseable {
		private final Mesh mesh;
		private final GpuBuffer pose, joints;
		private final ByteBuffer poseBytes = ByteBuffer.allocateDirect(POSE_BYTES).order(ByteOrder.nativeOrder()), jointBytes;

		Instance(Mesh mesh) {
			this.mesh = mesh;
			var device = RenderSystem.getDevice();
			int bytes = mesh.model.skinnedJointCount() * JOINT_BYTES;
			pose = device.createBuffer(() -> "deadcraft hero pose", GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_COPY_DST, POSE_BYTES);
			joints = device.createBuffer(() -> "deadcraft hero joints", GpuBuffer.USAGE_UNIFORM_TEXEL_BUFFER | GpuBuffer.USAGE_COPY_DST, bytes);
			jointBytes = ByteBuffer.allocateDirect(bytes).order(ByteOrder.nativeOrder());
		}

		/**
		 * Draws the hero this frame, posed by {@code joints} ({@link HeroModel#skin}'s matrices), tinted red
		 * if {@code red} (just hurt). Call while the
		 * level collects what to draw, before its render pass opens: uploads aren't allowed inside one.
		 */
		void submit(Matrix4f modelToCamera, int light, boolean red, float[] matrices) {
			submit(modelToCamera, light, red, matrices, 0, 0, 0, 0);
		}

		/**
		 * For things that stand in the world: {@code lampX}.. points to where most light comes from, as long as it matters
		 * (0 to 1). {@code kind}: 0 a hero, 1 a thing, 2 one with a lamp inside ({@code hero.fsh}).
		 */
		void submit(Matrix4f modelToCamera, int light, boolean red, float[] matrices, float lampX, float lampY, float lampZ, int kind) {
			modelToCamera.get(0, poseBytes);
			poseBytes.putInt(64, LightCoordsUtil.smoothBlock(light)).putInt(68, LightCoordsUtil.smoothSky(light))
				.putInt(72, OverlayTexture.v(red) + (plain ? 256 : 0)).putInt(76, (int) (System.nanoTime() / 1_000_000 % 1_000_000));
			poseBytes.putFloat(80, lampX).putFloat(84, lampY).putFloat(88, lampZ).putFloat(92, kind);
			jointBytes.asFloatBuffer().put(matrices, 0, jointBytes.capacity() / 4);
			var encoder = RenderSystem.getDevice().createCommandEncoder();
			encoder.writeToBuffer(pose.slice(), poseBytes.clear());
			encoder.writeToBuffer(joints.slice(), jointBytes.clear());
			if (!queue.contains(this)) queue.add(this);
		}

		@Override
		public void close() {
			queue.remove(this);
			pose.close();
			joints.close();
		}
	}

	/** Draws this frame's heroes into the level's open solid pass. */
	static void draw(RenderPass pass) {
		if (queue.isEmpty()) return;
		long t0 = System.nanoTime();
		try {
			var mc = Minecraft.getInstance();
			var samplers = RenderSystem.getSamplerCache();
			var clamp = samplers.getClampToEdge(FilterMode.LINEAR);
			for (boolean shining : new boolean[] {false, true}) {
				// Everyone's solid parts first: what shines through leaves no depth, so it would be drawn over.
				if (shining && queue.stream().noneMatch(h -> h.mesh.parts.stream().anyMatch(Part::additive))) break;
				pass.setPipeline(RenderSystem.getCompiledPipeline(pipeline(shining)));
				RenderSystem.bindDefaultUniforms(pass);
				pass.setUniform("DynamicTransforms", RenderSystem.getDynamicUniforms().writeTransform(RenderSystem.getModelViewMatrixCopy()));
				pass.setUniform("Sampler1", mc.gameRenderer.overlayTexture().getTextureView(), clamp);
				pass.setUniform("Sampler2", mc.gameRenderer.lightmap(), clamp);
				for (Instance hero : queue) {
					pass.setUniform("HeroPose", hero.pose);
					pass.setUniform("Joints", hero.joints);
					pass.setVertexBuffer(0, hero.mesh.vertices.slice());
					pass.setIndexBuffer(hero.mesh.indices, IndexType.INT);
					for (Part part : hero.mesh.parts) {
						if (part.additive != shining) continue;
						pass.setUniform("HeroPart", part.settings);
						texture(pass, "Sampler0", part.look.colour);
						texture(pass, "Relief", plain ? FLAT : part.look.relief);
						texture(pass, "Glow", plain ? DARK : part.look.glow);
						pass.drawIndexed(part.count(), 1, part.firstIndex(), 0, 0);
					}
				}
			}
		} catch (Throwable t) {
			fail("drawing", t);
		}
		queue.clear();
		drawNanos += System.nanoTime() - t0;
	}

	private static void texture(RenderPass pass, String sampler, Identifier id) {
		var texture = Minecraft.getInstance().getTextureManager().getTexture(id);
		pass.setUniform(sampler, texture.getTextureView(), texture.getSampler());
	}

	/** Minecraft's entity_cutout pipeline, with our vertices and shaders; {@code shining} adds to what is behind it. */
	private static RenderPipeline pipeline(boolean shining) {
		RenderPipeline made = shining ? additive : solid;
		if (made != null) return made;
		var b = RenderPipeline.builder()
			.withLocation(Identifier.fromNamespaceAndPath("deadcraft", shining ? "pipeline/hero_additive" : "pipeline/hero"))
			.withVertexShader(Identifier.fromNamespaceAndPath("deadcraft", "core/hero"))
			.withFragmentShader(Identifier.fromNamespaceAndPath("deadcraft", "core/hero"))
			.withBindGroupLayout(BindGroupLayouts.DYNAMIC_TRANSFORMS)
			.withBindGroupLayout(BindGroupLayouts.PROJECTION)
			.withBindGroupLayout(BindGroupLayouts.FOG)
			.withBindGroupLayout(BindGroupLayouts.LIGHTING)
			.withBindGroupLayout(BindGroupLayouts.SAMPLER0_SAMPLER1_SAMPLER2)
			.withBindGroupLayout(BindGroupLayout.builder().withUniform("HeroPose", UniformType.UNIFORM_BUFFER)
				.withUniform("Joints", UniformType.TEXEL_BUFFER, GpuFormat.RGBA32_FLOAT).withUniform("HeroPart", UniformType.UNIFORM_BUFFER)
				.withUniform("Relief", UniformType.COMBINED_IMAGE_SAMPLER).withUniform("Glow", UniformType.COMBINED_IMAGE_SAMPLER).build())
			.withVertexBinding(0, FORMAT)
			.withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
			.withCull(false);
		if (shining) {
			var usual = ColorTargetState.DEFAULT;
			additive = b.withShaderDefine("ADDITIVE")
				.withColorTargetState(new ColorTargetState(Optional.of(BlendFunction.TRANSLUCENT_PREMULTIPLIED_ALPHA), usual.format(), ColorTargetState.WRITE_COLOR))
				.withDepthStencilState(new DepthStencilState(DepthStencilState.DEFAULT.depthTest(), false)).build();
			return additive;
		}
		solid = b.withColorTargetState(ColorTargetState.DEFAULT).withDepthStencilState(DepthStencilState.DEFAULT).build();
		return solid;
	}
}
