#version 330
#extension GL_ARB_separate_shader_objects : require

// A Deadlock hero's surface (fabric-client/.../hero/HeroGpu.java): Minecraft's core/entity.fsh with PER_FACE_LIGHTING,
// but lit for each pixel, with the material's relief and glow. How the textures were worked out from Deadlock's
// materials: tools/hero-export/HeroMaterial.cs.

#include <minecraft:light.glsl>
#include <minecraft:fog.glsl>
#include <minecraft:dynamictransforms.glsl>

layout(std140) uniform HeroPose {
    mat4 ModelToCamera;
    ivec4 Light;
    vec4 Lamp;  // for things: where most light comes from, and in w 1, or 2 with a lamp inside
};
layout(std140) uniform HeroPart {
    vec4 Surface;  // alpha cutoff, alpha angle power, 1 if it has relief, light on its edges
    vec4 Scroll;   // texture movement a second
};
uniform sampler2D Sampler0;
uniform sampler2D Relief;
uniform sampler2D Glow;

layout(location = 0) in float sphericalVertexDistance;
layout(location = 1) in float cylindricalVertexDistance;
layout(location = 2) in vec4 vertexColor;
layout(location = 3) in vec3 position;  // from the camera
layout(location = 4) in vec4 lightMapColor;
layout(location = 5) in vec4 overlayColor;
layout(location = 6) in vec2 texCoord0;
layout(location = 7) in vec3 normal;
layout(location = 8) in float edge;
layout(location = 9) in float height;
layout(location = 10) in vec3 toLamp;

layout(location = 0) out vec4 fragColor;

// The normal map's directions are found from how position and texture change across the pixel, so the mesh needs no tangents.
vec3 relief(vec3 n) {
    vec3 along = dFdx(position), up = dFdy(position);
    vec2 duv1 = dFdx(texCoord0), duv2 = dFdy(texCoord0);
    vec3 a = cross(up, n), b = cross(n, along);
    vec3 t = a * duv1.x + b * duv2.x;
    vec3 v = a * duv1.y + b * duv2.y;
    float longest = max(dot(t, t), dot(v, v));
    // The pixel grid's own handedness against the surface's.
    float side = dot(cross(along, up), n) < 0.0 ? -1.0 : 1.0;
    if (longest < 1e-20) return n;
    float scale = side * inversesqrt(longest);
    vec3 m = texture(Relief, texCoord0).xyz * 2.0 - 1.0;
    return normalize(t * scale * m.x - v * scale * m.y + n * m.z);
}

float angleFade(vec3 n) {
    float power = Surface.y;
    float facing = abs(dot(normalize(position), n));
    return power == 0.0 ? 1.0 : pow(max(0.001, power < 0.0 ? 1.0 - facing : facing), abs(power));
}

void main() {
    vec4 color = texture(Sampler0, texCoord0);
    vec3 n = normalize(normal);
#ifdef ADDITIVE
    vec3 shine = color.rgb * vertexColor.rgb * color.a * vertexColor.a * angleFade(n);
    // Covers what is behind as far as it is bright: only added, a flame against the sky would turn white.
    float cover = max(shine.r, max(shine.g, shine.b));
    fragColor = apply_fog(vec4(shine, 1.0), sphericalVertexDistance, cylindricalVertexDistance, FogEnvironmentalStart, FogEnvironmentalEnd, FogRenderDistanceStart, FogRenderDistanceEnd, vec4(FogColor.rgb * cover, FogColor.a));
    fragColor.a = min(1.0, cover);
#else
    if (color.a * angleFade(n) < Surface.x) discard;
    if (!gl_FrontFacing) n = -n;
    if (Surface.z > 0.5) n = relief(n);
    bool thing = Lamp.w > 0.5;
    // Deadlock's colours are stronger than the blocks' around them.
    if (thing) color.rgb = mix(vec3(dot(color.rgb, vec3(0.299, 0.587, 0.114))), color.rgb, 0.82) * 0.92;
    vec3 own = color.rgb;
    color = vec4(color.rgb, 1.0) * minecraft_mix_light(Light0_Direction, Light1_Direction, n, vertexColor) * ColorModulator;
    // Deadlock's look: a bright line round everything, more from above, that keeps dark things readable.
    float rim = pow(1.0 - min(1.0, abs(dot(normalize(position), n))), 3.0) * (0.6 + 0.4 * n.y) * edge * (thing ? 0.3 : 1.0);
    color.rgb += (color.rgb * 0.8 + 0.2) * rim;
    color.rgb = mix(overlayColor.rgb, color.rgb, overlayColor.a);
    color *= lightMapColor;
    if (thing) {
        // Brighter towards the nearest lanterns, darker away from them and where it meets the ground.
        color.rgb *= clamp(1.0 + 0.45 * dot(n, Lamp.xyz), 0.5, 1.4) * mix(0.45, 1.0, smoothstep(0.0, 0.8, height));
        if (Lamp.w > 1.5) {
            float far = length(toLamp);
            color.rgb += own * vec3(1.0, 0.7, 0.36) * max(0.0, dot(n, toLamp / far)) * 0.95 / (1.0 + far * far * 0.6);
        }
    }
    color.rgb += texture(Glow, texCoord0).rgb;
    fragColor = apply_fog(color, sphericalVertexDistance, cylindricalVertexDistance, FogEnvironmentalStart, FogEnvironmentalEnd, FogRenderDistanceStart, FogRenderDistanceEnd, FogColor);
#endif
}
