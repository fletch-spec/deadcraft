#version 330
#extension GL_ARB_separate_shader_objects : require

// A Deadlock hero, skinned here (fabric-client/.../hero/HeroGpu.java). What Minecraft's core/entity.vsh does after its
// own posing, but the light, which hero.fsh works out for each pixel.

#include <minecraft:fog.glsl>
#include <minecraft:dynamictransforms.glsl>
#include <minecraft:projection.glsl>
#include <minecraft:sample_lightmap.glsl>

layout(std140) uniform HeroPose {
    mat4 ModelToCamera;
    ivec4 Light;  // Minecraft's block and sky light in x and y, the row of its overlay texture (red when hurt) in z (256 more: no light on the edges), milliseconds in w
    vec4 Lamp;   // for things: where most light comes from, and in w 1, or 2 with a lamp inside
};
layout(std140) uniform HeroPart {
    vec4 Surface;
    vec4 Scroll;  // texture movement a second
};
uniform samplerBuffer Joints;  // 3x4 matrices, a row each

layout(location = 0) in vec3 Position;
layout(location = 1) in vec3 Normal;
layout(location = 2) in vec2 UV0;
layout(location = 3) in vec4 Color;
layout(location = 4) in uvec4 JointIndex;
layout(location = 5) in uvec4 JointIndex2;
layout(location = 6) in vec4 JointWeight;
layout(location = 7) in vec4 JointWeight2;

uniform sampler2D Sampler1;
uniform sampler2D Sampler2;

layout(location = 0) out float sphericalVertexDistance;
layout(location = 1) out float cylindricalVertexDistance;
layout(location = 2) out vec4 vertexColor;
layout(location = 3) out vec3 position;
layout(location = 4) out vec4 lightMapColor;
layout(location = 5) out vec4 overlayColor;
layout(location = 6) out vec2 texCoord0;
layout(location = 7) out vec3 normal;
layout(location = 8) out float edge;
layout(location = 9) out float height;  // over the ground, metres
layout(location = 10) out vec3 toLamp;  // to the one inside

vec4 r0 = vec4(0.0), r1 = vec4(0.0), r2 = vec4(0.0);

void pull(uvec4 joints, vec4 weights) {
    for (int k = 0; k < 4; k++) {
        if (weights[k] <= 0.0) continue;
        int j = int(joints[k]) * 3;
        r0 += weights[k] * texelFetch(Joints, j);
        r1 += weights[k] * texelFetch(Joints, j + 1);
        r2 += weights[k] * texelFetch(Joints, j + 2);
    }
}

void main() {
    pull(JointIndex, JointWeight);
    pull(JointIndex2, JointWeight2);
    vec4 p = vec4(Position, 1.0);
    vec3 skinned = vec3(dot(r0, p), dot(r1, p), dot(r2, p));
    vec3 turned = vec3(dot(r0.xyz, Normal), dot(r1.xyz, Normal), dot(r2.xyz, Normal));
    position = (ModelToCamera * vec4(skinned, 1.0)).xyz;
    normal = mat3(ModelToCamera) * turned;  // the model's scale is the same on every axis
    float len = length(normal);
    normal = len > 1e-6 ? normal / len : normal;

    gl_Position = ProjMat * ModelViewMat * vec4(position, 1.0);
    sphericalVertexDistance = fog_spherical_distance(position);
    cylindricalVertexDistance = fog_cylindrical_distance(position);
    vertexColor = Color;
    lightMapColor = sample_lightmap(Sampler2, Light.xy);
    overlayColor = texelFetch(Sampler1, ivec2(0, Light.z & 255), 0);
    edge = Light.z >= 256 ? 0.0 : Surface.w;
    height = skinned.y;
    toLamp = (ModelToCamera * vec4(0.0, 2.1, 0.1, 1.0)).xyz - position;
    texCoord0 = UV0 + Scroll.xy * (float(Light.w) / 1000.0);
}
