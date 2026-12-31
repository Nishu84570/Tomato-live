import { useEffect, useRef, useState } from "react";
import * as THREE from "three";

function createModels(scene) {
    const materials = new Map();

    function material(color, metal = 0) {
        const key = `${color}:${metal}`;
        if (!materials.has(key)) {
            materials.set(key, new THREE.MeshStandardMaterial({
                color,
                metalness: metal,
                roughness: metal ? 0.34 : 0.69,
            }));
        }
        return materials.get(key);
    }

    function mesh(parent, geometry, color, x, y, z, metal = 0) {
        const m = new THREE.Mesh(geometry, material(color, metal));
        m.position.set(x, y, z);
        m.castShadow = true;
        m.receiveShadow = true;
        parent.add(m);
        return m;
    }

    function box(parent, w, h, d, x, y, z, color, metal = 0) {
        return mesh(parent, new THREE.BoxGeometry(w, h, d),
            color, x, y, z, metal);
    }

    function cylinder(parent, top, bottom, h, x, y, z, color, metal = 0) {
        return mesh(parent, new THREE.CylinderGeometry(top, bottom, h, 16),
            color, x, y, z, metal);
    }

    function sphere(parent, radius, x, y, z, color) {
        return mesh(parent, new THREE.SphereGeometry(radius, 16, 12),
            color, x, y, z);
    }

    function group(parent, x = 0, y = 0, z = 0) {
        const g = new THREE.Group();
        g.position.set(x, y, z);
        parent.add(g);
        return g;
    }

    function parcel(parent, x, y, z) {
        const g = group(parent, x, y, z);
        box(g, .54, .6, .4, 0, .3, 0, 0xb98555);
        box(g, .57, .11, .43, 0, .56, 0, 0xe3bd8e);
        box(g, .2, .17, .015, 0, .29, .206, 0xe95c55);
        return g;
    }

    function person(parent, x, y, z, chef, color = 0xe96650) {
        const g = group(parent, x, y, z);
        const skin = 0xd8a486;

        const legs = [-1, 1].map(side => {
            const hip = group(g, side * .15, .64, 0);

            mesh(
                hip,
                new THREE.CapsuleGeometry(.095, .23, 5, 12),
                0x293442, 0, -.14, 0
            );

            const knee = group(hip, 0, -.29, 0);

            mesh(
                knee,
                new THREE.CapsuleGeometry(.085, .18, 5, 12),
                0x344251, 0, -.13, 0
            );

            box(knee, .21, .13, .32,
                0, -.28, .07, 0x111820);

            return { hip, knee };
        });

                mesh(g,
            new THREE.CapsuleGeometry(.235, .26, 6, 16),
            chef ? 0xf1eee4 : color,
            0, .94, 0
        );

        if (chef) {
            box(g, .43, .46, .035, 0, .87, .22, 0x687b88);
            box(g, .61, .09, .43, 0, .66, 0, 0x46596b);
        }

        cylinder(g, .1, .1, .13, 0, 1.29, 0, skin);
        sphere(g, .245, 0, 1.52, 0, skin);
        sphere(g, .027, -.09, 1.55, .222, 0x202834);
        sphere(g, .027, .09, 1.55, .222, 0x202834);

        if (chef) {
            cylinder(g, .23, .22, .19, 0, 1.75, 0, 0xffffff);
            sphere(g, .255, 0, 1.96, 0, 0xf6f8ff);
        } else {
            sphere(g, .259, 0, 1.59, -.015, color);
            box(g, .37, .13, .08, 0, 1.54, .23, 0x1f3444);
        }

        const arms = [-1, 1].map(side => {
            const arm = group(g, side * .36, 1.17, 0);
            arm.rotation.z = side * .12;
            box(arm, .18, .32, .19, 0, -.16, 0,
                chef ? 0xf1eee4 : color);
            box(arm, .15, .25, .16, 0, -.43, 0, skin);
            sphere(arm, .09, 0, -.57, 0, skin);
            return arm;
        });

        return { g, arms, legs };
    }

    function scooter(parent, x, y, z, color, seated = false) {
        const g = group(parent, x, y, z);
        const wheels = [];

        for (const wx of [-.65, .65]) {
            const tire = mesh(g,
                new THREE.TorusGeometry(.28, .09, 10, 24),
                0x161b24, wx, .35, 0);
            wheels.push(tire);
            const hub = cylinder(g, .15, .15, .12,
                wx, .35, 0, 0xa9b3bc, .75);
            hub.rotation.x = Math.PI / 2;
        }

        box(g, 1.05, .24, .32, 0, .56, 0, color);
        box(g, .48, .36, .34, -.28, .58, 0, 0x34424e, .5);
        box(g, .54, .13, .35, -.14, .83, 0, 0x191f2a);
        const front = box(g, .11, .67, .13, .65, .7, 0, 0xaabac8, .8);
        front.rotation.z = -.2;
        box(g, .11, .11, .46, .55, 1.05, 0, 0x1b2431);
        box(g, .09, .2, .27, .75, .78, 0, 0xffe7ae);
        box(g, .58, .54, .51, -.68, 1.13, 0, color);
        box(g, .59, .055, .52, -.68, 1.42, 0, 0xf3e9db);
        box(g, .36, .22, .012, -.68, 1.15, .26, 0xf3e9db);

        if (seated) {
            const rider = person(g, -.02, .55, 0, false, color);
            rider.g.scale.setScalar(.58);
            rider.g.rotation.y = Math.PI / 2;
            rider.arms.forEach(arm => arm.rotation.x = -1.1);
        }

        return { g, wheels };
    }

    function building(parent, x, z, color, awning) {
        box(parent, 4.4, 3.25, 2.9, x, 1.625, z, color);
        box(parent, 4.7, .2, 3.2, x, 3.35, z, 0x272f3b);
        box(parent, .9, 1.7, .08, x, .85, z + 1.5, 0x293a48);
        for (const dx of [-1.35, 1.35]) {
            box(parent, 1.18, .98, .09, x + dx, 1.72, z + 1.5, 0x77abb9);
            box(parent, 1.22, .12, .15, x + dx, 1.17, z + 1.55, 0xeee0ca);
        }
        for (let i = 0; i < 12; i++) {
            const stripe = box(parent, .34, .11, .75,
                x - 1.87 + i * .34, 2.46, z + 1.8,
                i % 2 ? 0xf2eadd : awning);
            stripe.rotation.x = .18;
        }
        box(parent, 2.45, .45, .11, x, 2.92, z + 1.5, awning);
    }

    const platform = group(scene);
    box(platform, 22, .42, 13, 0, -.25, 0, 0x344152);

    function kitchen() {
        box(platform, 21.6, .12, 12.6, 0, .01, 0, 0xe2dacc);

        for (let x = -10; x <= 10; x++)
            box(platform, .014, .012, 12.5, x, .079, 0, 0xc2bbb0);
        for (let z = -6; z <= 6; z++)
            box(platform, 21.5, .012, .014, 0, .079, z, 0xc2bbb0);

        box(platform, 21.5, 3.5, .2, 0, 1.75, -6.2, 0x8fabb4);
        box(platform, .2, 3.5, 12.5, -10.7, 1.75, 0, 0xb9c8cc);

        for (let i = 0; i < 6; i++) {
            box(platform, 3.15, .95, 1.65, -8.2 + i * 3.25,
                .49, -4.05, 0x657d8a, .35);
            box(platform, 3.24, .14, 1.75, -8.2 + i * 3.25,
                1.03, -4.05, 0xc7cfd4, .6);
            box(platform, 1.12, .08, .1, -8.2 + i * 3.25,
                .65, -3.2, 0xd1dbe0, .7);
        }

        for (let i = 0; i < 3; i++) {
            const x = -6.9 + i * 3.5;
            cylinder(platform, .34, .34, .06, x, 1.15, -4, 0x343d45);
            cylinder(platform, .34, .3, .29, x, 1.34, -4, 0x9baeb7, .8);
            cylinder(platform, .35, .35, .05, x, 1.5, -4, 0xc7d2dc, .8);
        }

        box(platform, 6.8, .98, 1.75, -2.3, .55, .75, 0x576f7f, .28);
        box(platform, 6.95, .15, 1.9, -2.3, 1.09, .75, 0xe2e5e7, .4);
        box(platform, 5, 1.05, 1.65, 6.8, .55, -.5, 0x8b654f);
        box(platform, 5.12, .14, 1.76, 6.8, 1.15, -.5, 0xe9d8bd);

        for (let i = 0; i < 3; i++) {
            const x = -4.4 + i * 1.72;
            box(platform, .85, .06, .85, x, 1.2, .75, 0xb08758);
            cylinder(platform, .34, .34, .065, x, 1.27, .75, 0xe5b790);
            cylinder(platform, .29, .29, .035, x, 1.32, .75, 0xf4d37f);
            for (let j = 0; j < 5; j++) {
                const a = j * Math.PI * .4;
                sphere(platform, .055, x + Math.cos(a) * .2,
                    1.35, .75 + Math.sin(a) * .2, 0xce624e);
            }
        }

        for (let i = 0; i < 5; i++)
            box(platform, 1.7, 1.3, .08, -7.8 + i * 3.8,
                2.35, -6.07, 0xbfdbe2);

        // PREMIUM KITCHEN EQUIPMENT

        for (let i = 0; i < 3; i++) {
            const x = -6.9 + i * 3.5;

            box(platform, 2.4, .35, 1.65,
                x, 2.85, -4.04, 0x9caeb9, .7);

            box(platform, .75, .72, .68,
                x, 3.35, -4.4, 0x647987, .75);

            box(platform, 1.9, .028, .07,
                x, 2.65, -3.75, 0xffe4b0);

            cylinder(platform, .45, .45, .055,
                x, 1.14, -3.8, 0x202938);

            cylinder(platform, .38, .29, .17,
                x, 1.25, -3.8, 0x27313c, .65);

            box(platform, .78, .07, .095,
                x + .63, 1.31, -3.8, 0x242c35);

            for (let j = 0; j < 3; j++) {
                sphere(platform, .065,
                    x - .18 + j * .16,
                    1.4, -3.8,
                    j % 2 ? 0xe9b44f : 0xcd5943);
            }
        }

        for (let i = 0; i < 4; i++) {
            cylinder(platform, .35, .33, .045,
                2.2, 1.2 + i * .055, .75, 0xf2f5f4);
        }

        const packer = person(
            platform, 6.6, .08, 1.1, true
        );

        packer.g.rotation.y = Math.PI;

        const chefs = Array.from({ length: 3 }, (_, i) =>
            person(platform, -5.9 + i * 3.25, .08, -1.65, true));

        const incoming = Array.from({ length: 4 }, (_, i) =>
            parcel(platform, -8.3 + i * .65, 1.11, -4));

        const ready = Array.from({ length: 5 }, (_, i) =>
            parcel(platform, 4.9 + i * .84, 1.22, -.5));

        const handover = person(platform, 7.3, .08, 1.35, false, 0xed7552);
        const handoverBag = parcel(handover.g, 0, .67, .45);

        const steam = Array.from({ length: 6 }, (_, i) =>
            sphere(platform, .1 + (i % 3) * .035,
                -6.9 + Math.floor(i / 2) * 3.5,
                1.7, -4, 0xebf4f7));

        return (t, overview) => {
            incoming.forEach((item, i) => {
                item.visible = i < Number(overview.incoming ?? 0);
            });
            ready.forEach((item, i) => {
                item.visible = i < Number(overview.ready ?? 0);
            });
            chefs.forEach((chef, i) => {
                const active =
                    i < Number(overview.preparing ?? 0);

                const x = -5.9 + i * 3.25;
                const phase = (t + i * 3.5) % 16;

                let walking = false;
                let walkAmount = 0;
                let facing = 0;
                let cooking = false;

                if (active) {

                    if (phase < 3) {
                        walking = true;
                        walkAmount = phase / 3;
                        facing = Math.PI;

                    } else if (phase < 9) {
                        walkAmount = 1;
                        facing = Math.PI;
                        cooking = true;

                    } else if (phase < 12) {
                        walking = true;
                        walkAmount = 1 - (phase - 9) / 3;
                        facing = 0;

                    } else {
                        cooking = true;
                        facing = 0;
                    }
                }

                chef.g.position.x = x - walkAmount * .85;
                chef.g.position.z = -.9 - walkAmount * 1.95;
                chef.g.position.y = .08 +
                    (walking ? Math.abs(Math.sin(t * 6)) * .035 : 0);

                chef.g.rotation.y = facing;

                chef.legs.forEach(({ hip, knee }, j) => {
                    const swing = walking
                        ? Math.sin(t * 6 + j * Math.PI + i) * .35
                        : 0;

                    hip.rotation.x = swing;
                    knee.rotation.x = walking
                        ? Math.max(0, -swing) * .65
                        : 0;
                });

                chef.arms.forEach((arm, j) => {
                    arm.rotation.x = walking
                        ? Math.sin(t * 6 + j * Math.PI) * .28
                        : cooking
                            ? -1.05 + Math.sin(t * 4 + j + i) * .28
                            : 0;

                    arm.rotation.z = j ? .14 : -.14;
                });
            });
            steam.forEach((p, i) => {
                p.visible = Math.floor(i / 2) < Number(overview.preparing ?? 0);
                const f = (t * .55 + i * .17) % 1;
                p.position.y = 1.68 + f * .65;
                p.scale.setScalar(1 - f * .7);
            });
                        handover.g.visible = false;

            const packing = Number(overview.ready ?? 0) > 0;

            packer.arms.forEach((arm, j) => {
                arm.rotation.x = packing
                    ? -.95 + Math.sin(t * 3.5 + j) * .3
                    : 0;
            });
            handover.arms.forEach(arm => arm.rotation.x = -.75);
            handoverBag.position.y = .72;
            handover.g.rotation.y = Math.PI;
        };
    }

    function delivery() {
        box(platform, 21.7, .12, 12.7, 0, .02, 0, 0x52616c);
        box(platform, 21.6, .06, 5.6, 0, .1, 2.85, 0x303b48);
        box(platform, 21.6, .18, 2.6, 0, .15, -1.7, 0xb5b6ad);

        for (let x = -9.5; x < 10; x += 2.2)
            box(platform, 1.08, .018, .075, x, .14, 2.8, 0xe3c97f);

        for (let i = 0; i < 6; i++)
            box(platform, .24, .018, 1.1, 7.1 + i * .43, .14, 4.35, 0xe1e8e8);

        building(platform, -6.7, -4.35, 0xe2ccb2, 0xd96651);
        building(platform, 0, -4.35, 0xb8cfd0, 0x548e91);
        building(platform, 6.7, -4.35, 0xd2c0d8, 0x8275a5);

        for (const x of [-3.8, 3.8, 10]) {
            cylinder(platform, .1, .15, 1.6, x, .9, -2.2, 0x735746);
            sphere(platform, .66, x, 2, -2.2, 0x648a68);
            sphere(platform, .46, x + .25, 2.25, -2.15, 0x7da477);
        }

        for (const x of [-9, 0, 9]) {
            cylinder(platform, .055, .08, 2.8, x, 1.5, -.4, 0x38495a, .55);
            box(platform, .48, .12, .24, x + .19, 2.9, -.4, 0xf0dba3);
        }

        const colors = [0xe57555, 0x3eb8a6, 0x8294d0, 0xe3b36a];

        const parked = colors.map((c, i) =>
            scooter(platform, -8 + i * 2.05, .24, -1.65, c));

        const waiting = colors.map((c, i) =>
            person(platform, -8 + i * 2.05, .24, -.65, false, c));

        const moving = colors.map((c, i) =>
            scooter(platform, -8 + i * 4, .14, 3.6, c, true));

        const pickups = colors.slice(0, 2).map((c, i) =>
            scooter(platform, 4 + i * 2, .24, -1.5, c, true));

        return (t, overview) => {
            const idle = Number(overview.idleRiders ?? 0);
            const delivering = Number(overview.delivering ?? 0);
            const assigned = Number(overview.assigned ?? 0);

            parked.forEach((bike, i) => {
                bike.g.visible = i < idle;
            });
            waiting.forEach((actor, i) => {
                actor.g.visible = i < idle;
                actor.g.rotation.y = i % 2 ? -Math.PI / 2 : Math.PI / 2;
                actor.arms[0].rotation.x = -.22 + Math.sin(t * 2 + i) * .24;
                actor.arms[1].rotation.x = -.15;
            });
            moving.forEach((bike, i) => {
                bike.g.visible = i < delivering;
                bike.g.position.x = -10 + ((t * 1.75 + i * 5.1) % 20);
                bike.g.position.z = 3.1 + (i % 2) * .9;
                bike.wheels.forEach(wheel => wheel.rotation.z = -t * 6);
            });
            pickups.forEach((bike, i) => {
                bike.g.visible = i < assigned;
                bike.g.position.x = 8.8 - ((t * .75 + i * 2.5) % 5);
                bike.g.rotation.y = Math.PI;
                bike.wheels.forEach(wheel => wheel.rotation.z = -t * 3);
            });
        };
    }

    return { kitchen, delivery };
}

export default function SimulationScene3D({ overview, mode }) {
    const host = useRef(null);
    const data = useRef(overview);
    const redraw = useRef(null);
    const [failed, setFailed] = useState(false);

    useEffect(() => {
        data.current = overview;
        redraw.current?.();
    }, [overview]);

    useEffect(() => {
        const container = host.current;
        if (!container) return;

        let renderer;
        let scene;
        let camera;
        let frame = 0;
        let visible = true;
        let lastFrame = 0;
        let stop = false;
        let intersection;
        let resizeObserver;

        const reduced = window.matchMedia("(prefers-reduced-motion: reduce)");

        function cancelFrame() {
            if (frame) cancelAnimationFrame(frame);
            frame = 0;
        }

        function dispose() {
            if (scene) {
                const geometries = new Set();
                const materials = new Set();
                scene.traverse(obj => {
                    if (obj.geometry) geometries.add(obj.geometry);
                    if (obj.material) {
                        for (const m of [].concat(obj.material)) materials.add(m);
                    }
                });
                geometries.forEach(g => g.dispose());
                materials.forEach(m => m.dispose());
            }
            renderer?.dispose();
            renderer?.domElement.remove();
        }

        try {
            scene = new THREE.Scene();
            scene.background = new THREE.Color(0x111c2b);

            renderer = new THREE.WebGLRenderer({ antialias: true });
            renderer.setPixelRatio(Math.min(window.devicePixelRatio || 1, 1.5));
            renderer.shadowMap.enabled = true;
            renderer.shadowMap.type = THREE.PCFSoftShadowMap;
            renderer.outputColorSpace = THREE.SRGBColorSpace;
            renderer.toneMapping = THREE.ACESFilmicToneMapping;
            renderer.toneMappingExposure = 1.12;
            renderer.domElement.setAttribute("aria-hidden", "true");
            container.appendChild(renderer.domElement);

            camera = new THREE.OrthographicCamera(-14, 14, 8, -8, .1, 100);
            camera.position.set(15, 13, 21);
            camera.lookAt(0, .8, 0);

            scene.add(new THREE.HemisphereLight(0xe6f2ff, 0x66707b, 2.1));

            const sun = new THREE.DirectionalLight(0xffe5ca, 3.2);
            sun.position.set(-10, 18, 12);
            sun.castShadow = true;
            sun.shadow.mapSize.set(1024, 1024);
            Object.assign(sun.shadow.camera, {
                left: -15, right: 15, top: 15, bottom: -15, near: .5, far: 60
            });
            sun.shadow.normalBias = .025;
            scene.add(sun);

            const fill = new THREE.DirectionalLight(0x91c9ff, .9);
            fill.position.set(12, 8, -9);
            scene.add(fill);

            const models = createModels(scene);
            const animate = mode === "restaurant"
                ? models.kitchen()
                : models.delivery();

            function tick(ms) {
                frame = 0;

                if (stop || !visible || document.hidden) return;

                if (reduced.matches || ms - lastFrame >= 32) {
                    animate(reduced.matches ? 0 : ms / 1000, data.current ?? {});
                    renderer.render(scene, camera);
                    lastFrame = ms;
                }

                if (!reduced.matches) frame = requestAnimationFrame(tick);
            }

            function kick() {
                if (!stop && !frame && visible && !document.hidden) {
                    frame = requestAnimationFrame(tick);
                }
            }

            function resize() {
                const w = container.clientWidth;
                const h = container.clientHeight;
                if (!w || !h) return;
                const aspect = w / h;
                const half = Math.max(7.5, 11.8 / aspect);
                camera.left = -half * aspect;
                camera.right = half * aspect;
                camera.top = half;
                camera.bottom = -half;
                camera.updateProjectionMatrix();
                renderer.setSize(w, h, false);
                kick();
            }

            function onVisibility() {
                if (document.hidden) cancelFrame();
                else kick();
            }

            function onLost(event) {
                event.preventDefault();
                stop = true;
                cancelFrame();
                setFailed(true);
            }

            redraw.current = kick;

            resizeObserver = new ResizeObserver(resize);
            resizeObserver.observe(container);

            if (typeof IntersectionObserver !== "undefined") {
                intersection = new IntersectionObserver(entries => {
                    visible = entries[0].isIntersecting;
                    if (visible) kick();
                    else cancelFrame();
                }, { rootMargin: "60px" });
                intersection.observe(container);
            }

            document.addEventListener("visibilitychange", onVisibility);
            reduced.addEventListener("change", kick);
            renderer.domElement.addEventListener("webglcontextlost", onLost);

            resize();

            return () => {
                stop = true;
                redraw.current = null;
                cancelFrame();
                resizeObserver?.disconnect();
                intersection?.disconnect();
                document.removeEventListener("visibilitychange", onVisibility);
                reduced.removeEventListener("change", kick);
                renderer.domElement.removeEventListener("webglcontextlost", onLost);
                dispose();
            };

        } catch {
            stop = true;
            cancelFrame();
            resizeObserver?.disconnect();
            intersection?.disconnect();
            dispose();
            setFailed(true);
        }
    }, [mode]);

    if (failed) {
        return (
            <div className="sim-scene-fallback">
                3D is unavailable on this device.
                Live statistics remain available above.
            </div>
        );
    }

    return (
        <div className="sim-scene-frame">
            <div className="sim-scene-viewport" ref={host} />
            <span className="sim-scene-caption">
                Representative 3D visualization of live network activity
            </span>
        </div>
    );
}
