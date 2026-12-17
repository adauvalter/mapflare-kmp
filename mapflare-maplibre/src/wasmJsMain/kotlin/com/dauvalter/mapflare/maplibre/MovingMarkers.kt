@file:OptIn(ExperimentalWasmJsInterop::class)

package com.dauvalter.mapflare.maplibre

import kotlin.js.ExperimentalWasmJsInterop
import kotlin.js.js

/**
 * Draws markers that move. MapLibre GL JS prepares its own symbols in the background, some frames late, and
 * markers that move with the camera would tremble against it. These are drawn in the frame in which they change.
 *
 * It looks the same as the symbols: those that face the viewer keep their size in the plane of the screen, the
 * flat ones lie on the map, and both get a bit smaller far away.
 *
 * @param isFlat Which of the markers in the data it draws.
 */
internal fun addMovingMarkers(map: JsMap, id: String, isFlat: Boolean): Unit = js(
    """{
        const vertexShader = `#version 300 es
            in vec4 position; in vec3 look; out vec3 v;
            void main() { gl_Position = position; v = look; }`;
        const fragmentShader = `#version 300 es
            precision mediump float; in vec3 v; uniform sampler2D picture; out vec4 color;
            void main() { color = texture(picture, v.xy) * v.z; }`;
        let program, buffer, array;
        const textures = new Map();

        const textureOf = (gl, image) => {
            let texture = textures.get(image);
            if (!texture) {
                texture = gl.createTexture();
                textures.set(image, texture);
                gl.bindTexture(gl.TEXTURE_2D, texture);
                gl.pixelStorei(gl.UNPACK_FLIP_Y_WEBGL, false);
                gl.pixelStorei(gl.UNPACK_PREMULTIPLY_ALPHA_WEBGL, true);
                gl.texImage2D(gl.TEXTURE_2D, 0, gl.RGBA, image.width, image.height, 0, gl.RGBA, gl.UNSIGNED_BYTE, image.data);
                for (const side of [gl.TEXTURE_WRAP_S, gl.TEXTURE_WRAP_T]) {
                    gl.texParameteri(gl.TEXTURE_2D, side, gl.CLAMP_TO_EDGE);
                }
                for (const filter of [gl.TEXTURE_MIN_FILTER, gl.TEXTURE_MAG_FILTER]) {
                    gl.texParameteri(gl.TEXTURE_2D, filter, gl.LINEAR);
                }
            }
            return texture;
        };

        const layer = {
            id: id, type: "custom", renderingMode: "2d",
            onAdd(map, gl) {
                program = gl.createProgram();
                for (const [type, source] of [[gl.VERTEX_SHADER, vertexShader], [gl.FRAGMENT_SHADER, fragmentShader]]) {
                    const shader = gl.createShader(type);
                    gl.shaderSource(shader, source);
                    gl.compileShader(shader);
                    gl.attachShader(program, shader);
                }
                gl.bindAttribLocation(program, 0, "position");
                gl.bindAttribLocation(program, 1, "look");
                gl.linkProgram(program);
                buffer = gl.createBuffer();
                array = gl.createVertexArray();
            },
            onRemove(map, gl) {
                for (const texture of textures.values()) gl.deleteTexture(texture);
                textures.clear();
                gl.deleteBuffer(buffer);
                gl.deleteVertexArray(array);
                gl.deleteProgram(program);
            },
            render(gl, frame) {
                const images = map.mapflareImages || new Map();
                for (const [image, texture] of textures) {
                    if (images.get(image.id) !== image) {
                        gl.deleteTexture(texture);
                        textures.delete(image);
                    }
                }
                const markers = (map.mapflareMoving || []).filter((it) => it.properties.flat === isFlat)
                    .map((it, i) => [it, i])
                    .sort(([a, i], [b, j]) => a.properties.order - b.properties.order || i - j);
                if (markers.length === 0) return;

                const matrix = frame.defaultProjectionData.mainMatrix;
                const toClip = (x, y) => [0, 1, 2, 3].map((i) => matrix[i] * x + matrix[i + 4] * y + matrix[i + 12]);
                const { clientWidth, clientHeight } = map.getCanvas();
                const center = map.getCenter();
                const distance = map.transform.cameraToCenterDistance;
                const worldSize = 512 * Math.pow(2, map.getZoom());

                gl.useProgram(program);
                gl.bindVertexArray(array);
                gl.bindBuffer(gl.ARRAY_BUFFER, buffer);
                gl.enableVertexAttribArray(0);
                gl.enableVertexAttribArray(1);
                gl.vertexAttribPointer(0, 4, gl.FLOAT, false, 28, 0);
                gl.vertexAttribPointer(1, 3, gl.FLOAT, false, 28, 16);
                gl.enable(gl.BLEND);
                gl.blendFunc(gl.ONE, gl.ONE_MINUS_SRC_ALPHA);
                gl.disable(gl.DEPTH_TEST);
                gl.disable(gl.STENCIL_TEST);
                gl.disable(gl.CULL_FACE);
                gl.activeTexture(gl.TEXTURE0);
                gl.uniform1i(gl.getUniformLocation(program, "picture"), 0);

                for (const [marker] of markers) {
                    const { image: name, opacity, rotation, offset } = marker.properties;
                    const image = images.get(name);
                    if (!image) continue;
                    let [lng, lat] = marker.geometry.coordinates;
                    lng -= 360 * Math.round((lng - center.lng) / 360);
                    const x = (lng + 180) / 360;
                    const sine = Math.sin(lat * Math.PI / 180);
                    const y = 0.5 - Math.log((1 + sine) / (1 - sine)) / (4 * Math.PI);
                    const anchor = toClip(x, y);
                    if (anchor[3] <= 0) continue;
                    const ratio = isFlat ? anchor[3] / distance : distance / anchor[3];
                    const size = Math.min(Math.max(0.5 + 0.5 * ratio, 0), 4);
                    const width = image.width / image.density, height = image.height / image.density;
                    const angle = rotation * Math.PI / 180, cos = Math.cos(angle), sin = Math.sin(angle);
                    const data = [];
                    for (const [u, v] of [[0, 0], [1, 0], [0, 1], [1, 1]]) {
                        const left = ((u - 0.5) * width + offset[0]) * size, top = ((v - 0.5) * height + offset[1]) * size;
                        const dx = left * cos - top * sin, dy = left * sin + top * cos;
                        const corner = isFlat ? toClip(x + dx / worldSize, y + dy / worldSize) : [
                            anchor[0] + dx * 2 / clientWidth * anchor[3],
                            anchor[1] - dy * 2 / clientHeight * anchor[3], 0, anchor[3],
                        ];
                        data.push(corner[0], corner[1], 0, corner[3], u, v, opacity);
                    }
                    gl.bindTexture(gl.TEXTURE_2D, textureOf(gl, image));
                    gl.bufferData(gl.ARRAY_BUFFER, new Float32Array(data), gl.DYNAMIC_DRAW);
                    gl.drawArrays(gl.TRIANGLE_STRIP, 0, 4);
                }
                gl.bindVertexArray(null);
            },
        };
        map.addLayer(layer);
    }""",
)

/** [geoJson] holds the same features as the source of the other markers. */
internal fun setMovingMarkers(map: JsMap, geoJson: String): Unit =
    js("{ map.mapflareMoving = JSON.parse(geoJson).features; }")

/**
 * Draws the map before the browser shows the next frame. By itself it would wait for the frame after, and be
 * one behind everything that Compose draws. Several calls in one frame draw it once.
 */
internal fun drawSoon(map: JsMap): Unit = js(
    """{
        if (map.mapflareDraws) return;
        map.mapflareDraws = true;
        queueMicrotask(() => {
            map.mapflareDraws = false;
            if (!map._removed) map.redraw();
        });
    }""",
)
