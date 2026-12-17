uniform sampler2D WindowSampler;

bool isOutsideWindow() {
    float id = texelFetch(WindowSampler, ivec2(gl_FragCoord.xy), 0).r * 255.0;

    return abs(id - WindowId) > 0.5;
}
