#version 330
#extension GL_ARB_separate_shader_objects : require

// A Deadlock hero, skinned here (fabric-client/.../hero/HeroGpu.java). Everything after the skinning, and all of
// the outputs, follow Minecraft's core/entity.vsh with PER_FACE_LIGHTING, whose fragment shader this is drawn with.

#include <minecraft:light.glsl>
#include <minecraft:fog.glsl>
#include <minecraft:dynamictransforms.glsl>
#include <minecraft:projection.glsl>
#include <minecraft:sample_lightmap.glsl>

layout(std140) uniform HeroPose {
    mat4 ModelToCamera;
    ivec4 Light;  // Minecraft's block and sky light in x and y, the row of its overlay texture (red when hurt) in z
};
uniform samplerBuffer Joints;  // 3x4 matrices, a row each

layout(location = 0) in vec3 Position;
layout(location = 1) in vec3 Normal;
layout(location = 2) in vec2 UV0;
layout(location = 3) in vec4 Color;
layout(location = 4) in uvec4 JointIndex;
layout(location = 5) in vec4 JointWeight;

uniform sampler2D Sampler1;
uniform sampler2D Sampler2;

layout(location = 0) out float sphericalVertexDistance;
layout(location = 1) out float cylindricalVertexDistance;
layout(location = 2) out vec4 vertexPerFaceColorBack;
layout(location = 3) out vec4 vertexPerFaceColorFront;
layout(location = 4) out vec4 lightMapColor;
layout(location = 5) out vec4 overlayColor;
layout(location = 6) out vec2 texCoord0;

void main() {
    vec4 r0 = vec4(0.0), r1 = vec4(0.0), r2 = vec4(0.0);
    for (int k = 0; k < 4; k++) {
        int j = int(JointIndex[k]) * 3;
        r0 += JointWeight[k] * texelFetch(Joints, j);
        r1 += JointWeight[k] * texelFetch(Joints, j + 1);
        r2 += JointWeight[k] * texelFetch(Joints, j + 2);
    }
    vec4 p = vec4(Position, 1.0);
    vec3 skinned = vec3(dot(r0, p), dot(r1, p), dot(r2, p));
    vec3 turned = vec3(dot(r0.xyz, Normal), dot(r1.xyz, Normal), dot(r2.xyz, Normal));
    vec3 position = (ModelToCamera * vec4(skinned, 1.0)).xyz;
    vec3 normal = mat3(ModelToCamera) * turned;  // the model's scale is the same on every axis
    float len = length(normal);
    normal = len > 1e-6 ? normal / len : normal;

    gl_Position = ProjMat * ModelViewMat * vec4(position, 1.0);
    sphericalVertexDistance = fog_spherical_distance(position);
    cylindricalVertexDistance = fog_cylindrical_distance(position);
    vec2 light = minecraft_compute_light(Light0_Direction, Light1_Direction, normal);
    vertexPerFaceColorBack = minecraft_mix_light_separate(-light, Color);
    vertexPerFaceColorFront = minecraft_mix_light_separate(light, Color);
    lightMapColor = sample_lightmap(Sampler2, Light.xy);
    overlayColor = texelFetch(Sampler1, ivec2(0, Light.z), 0);
    texCoord0 = UV0;
}
