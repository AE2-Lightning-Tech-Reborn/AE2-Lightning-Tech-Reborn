#version 330
#extension GL_ARB_separate_shader_objects : require

layout(location = 0) in vec3 Position;
layout(location = 1) in vec4 Color;
layout(location = 2) in vec3 Normal;

#include <minecraft:dynamictransforms.glsl>
#include <minecraft:projection.glsl>
#include <minecraft:globals.glsl>
#define EffectTime (GameTime * 1200.0)

layout(location = 0) out vec4 vertexColor;
layout(location = 1) out vec3 effectNormal;
layout(location = 2) out vec3 effectPosition;
layout(location = 3) out vec3 viewNormal;
layout(location = 4) out float pulse;

void main() {
    vec3 normal = normalize(Normal);
    float phase = dot(normal, vec3(5.3, 7.1, 9.7)) + EffectTime * 2.2;
    pulse = 0.5 + 0.5 * sin(phase);

    float displacement = sin(phase * 1.7) * 0.012 * Color.a;
    vec3 displacedPosition = Position + normal * displacement;
    gl_Position = ProjMat * ModelViewMat * vec4(displacedPosition, 1.0);

    vertexColor = Color;
    effectNormal = normal;
    effectPosition = Position;
    viewNormal = normalize(mat3(ModelViewMat) * normal);
}
