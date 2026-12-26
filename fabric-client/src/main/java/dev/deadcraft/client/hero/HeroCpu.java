package dev.deadcraft.client.hero;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

/**
 * A hero skinned on the CPU and handed to Minecraft as ordinary entity triangles: about 1 ms a frame each. Used
 * where {@link HeroGpu} can't draw: in the inventory screen's preview, and if the graphics card path fails. Without the
 * relief and glow that one has.
 */
final class HeroCpu {
	private final HeroModel model;
	private final float[] skinned, skinnedNormals;

	HeroCpu(HeroModel model) {
		this.model = model;
		skinned = new float[model.positions.length];
		skinnedNormals = new float[model.normals.length];
	}

	void submit(PoseStack poseStack, SubmitNodeCollector collector, RenderType[] renderTypes, int light, boolean red, float[] joints) {
		skin(joints);
		for (int i = 0; i < renderTypes.length; i++) {
			int[] indices = model.materials.get(i).indices();
			if (indices.length == 0) continue;
			collector.submitCustomGeometry(poseStack, renderTypes[i], (pose, consumer) -> emit(pose, consumer, indices, light, OverlayTexture.pack(0f, red)));
		}
	}

	void skin(float[] m) {
		float[] p = model.positions, n = model.normals, w = model.weights;
		int[] j = model.joints;
		for (int v = 0, nv = model.vertexCount(); v < nv; v++) {
			float x = p[v * 3], y = p[v * 3 + 1], z = p[v * 3 + 2];
			float nx = n[v * 3], ny = n[v * 3 + 1], nz = n[v * 3 + 2];
			float px = 0, py = 0, pz = 0, qx = 0, qy = 0, qz = 0;
			for (int k = 0; k < HeroModel.INFLUENCES; k++) {
				float wt = w[v * HeroModel.INFLUENCES + k];
				if (wt <= 0) continue;
				int b = j[v * HeroModel.INFLUENCES + k] * 12;
				px += wt * (m[b] * x + m[b + 1] * y + m[b + 2] * z + m[b + 3]);
				py += wt * (m[b + 4] * x + m[b + 5] * y + m[b + 6] * z + m[b + 7]);
				pz += wt * (m[b + 8] * x + m[b + 9] * y + m[b + 10] * z + m[b + 11]);
				qx += wt * (m[b] * nx + m[b + 1] * ny + m[b + 2] * nz);
				qy += wt * (m[b + 4] * nx + m[b + 5] * ny + m[b + 6] * nz);
				qz += wt * (m[b + 8] * nx + m[b + 9] * ny + m[b + 10] * nz);
			}
			skinned[v * 3] = px;
			skinned[v * 3 + 1] = py;
			skinned[v * 3 + 2] = pz;
			float len = (float) Math.sqrt(qx * qx + qy * qy + qz * qz);
			if (len > 1e-6f) {
				qx /= len;
				qy /= len;
				qz /= len;
			}
			skinnedNormals[v * 3] = qx;
			skinnedNormals[v * 3 + 1] = qy;
			skinnedNormals[v * 3 + 2] = qz;
		}
	}

	/** Triangles as quads with the last corner repeated: entity render types draw quads. */
	private void emit(PoseStack.Pose pose, VertexConsumer consumer, int[] indices, int light, int overlay) {
		Matrix4f mp = pose.pose();
		Matrix3f mn = pose.normal();
		float[] uv = model.uvs;
		int[] colours = model.colours;
		for (int t = 0; t < indices.length; t += 3) {
			for (int k = 0; k < 4; k++) {
				int v = indices[t + Math.min(k, 2)];
				float x = skinned[v * 3], y = skinned[v * 3 + 1], z = skinned[v * 3 + 2];
				float wx = mp.m00() * x + mp.m10() * y + mp.m20() * z + mp.m30();
				float wy = mp.m01() * x + mp.m11() * y + mp.m21() * z + mp.m31();
				float wz = mp.m02() * x + mp.m12() * y + mp.m22() * z + mp.m32();
				float nx = skinnedNormals[v * 3], ny = skinnedNormals[v * 3 + 1], nz = skinnedNormals[v * 3 + 2];
				float tx = mn.m00() * nx + mn.m10() * ny + mn.m20() * nz;
				float ty = mn.m01() * nx + mn.m11() * ny + mn.m21() * nz;
				float tz = mn.m02() * nx + mn.m12() * ny + mn.m22() * nz;
				int rgba = colours[v];
				int argb = (rgba & 0xFF) << 24 | rgba >>> 8;
				consumer.addVertex(wx, wy, wz, argb, uv[v * 2], uv[v * 2 + 1], overlay, light, tx, ty, tz);
			}
		}
	}
}
