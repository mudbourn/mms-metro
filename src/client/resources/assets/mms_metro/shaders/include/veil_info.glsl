layout(std140) uniform VeilInfo {
    vec3 SkyColor;
    float SkyLightFactor;
    vec3 FogColor;
    float Brightness;
    vec3 SkyLightColor;
    float FogStart;
    vec3 AmbientColor;
    float FogEnd;
    vec3 BlockLightTint;
    float EdgeStart;
    float EdgeEnd;
    float WindowId;
};
