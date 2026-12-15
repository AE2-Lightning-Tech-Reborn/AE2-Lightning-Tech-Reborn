#version 330
#extension GL_ARB_separate_shader_objects : require
#include <minecraft:dynamictransforms.glsl>
#include <minecraft:projection.glsl>

layout(location = 0) in vec3 Position;
layout(location = 1) in vec4 Color;
layout(location = 2) in vec2 UV0;
layout(location = 3) in ivec2 UV2;



layout(location = 0) out vec2 surfaceUV;
layout(location = 1) out vec4 surfaceShade;
layout(location = 2) out vec2 modelDepthHeight;

void main() {
    gl_Position = ProjMat * ModelViewMat * vec4(Position, 1.0);
    // UV0 is a model-local face projection, independent of camera/world transforms.
    surfaceUV = UV0;
    surfaceShade = Color;
    modelDepthHeight = vec2(UV2) / 4096.0;
}
