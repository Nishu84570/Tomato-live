import * as THREE from "three";

let cachedSprites;

export function getTrackingRiderSprites() {
    if (cachedSprites) return cachedSprites;

    const scene = new THREE.Scene();

    const renderer = new THREE.WebGLRenderer({
        alpha: true,
        antialias: true,
        preserveDrawingBuffer: true
    });

    renderer.setSize(160, 160);
    renderer.setClearColor(0x000000, 0);
    renderer.outputColorSpace = THREE.SRGBColorSpace;
    renderer.toneMapping = THREE.ACESFilmicToneMapping;

    const camera = new THREE.OrthographicCamera(
        -1.9, 1.9, 1.9, -1.9, .1, 30
    );

    camera.position.set(0, 5, 8);
    camera.lookAt(0, .85, 0);

    scene.add(new THREE.HemisphereLight(
        0xffffff, 0x7e899a, 2.7
    ));

    const light = new THREE.DirectionalLight(0xffecd5, 3.6);
    light.position.set(-3, 6, 5);
    scene.add(light);

    const root = new THREE.Group();
    scene.add(root);

    const materials = new Map();

    function material(color, metalness = 0) {
        const key = `${color}-${metalness}`;

        if (!materials.has(key)) {
            materials.set(key, new THREE.MeshStandardMaterial({
                color,
                metalness,
                roughness: metalness ? .28 : .65
            }));
        }

        return materials.get(key);
    }

    function mesh(parent, geometry, color, x, y, z, metal = 0) {
        const object = new THREE.Mesh(
            geometry, material(color, metal)
        );

        object.position.set(x, y, z);
        parent.add(object);

        return object;
    }

    function box(parent, w, h, d, x, y, z, color) {
        return mesh(parent, new THREE.BoxGeometry(w, h, d),
            color, x, y, z);
    }

    function sphere(parent, radius, x, y, z, color, scale = [1,1,1]) {
        const object = mesh(parent,
            new THREE.SphereGeometry(radius, 24, 16),
            color, x, y, z);

        object.scale.set(...scale);

        return object;
    }

    function tube(parent, start, end, radius, color, metal = 0) {
        const a = new THREE.Vector3(...start);
        const b = new THREE.Vector3(...end);

        const direction = b.clone().sub(a);
        const center = a.clone().add(b).multiplyScalar(.5);

        const object = mesh(parent,
            new THREE.CylinderGeometry(
                radius, radius, direction.length(), 12
            ),
            color,
            center.x, center.y, center.z, metal
        );

        object.quaternion.setFromUnitVectors(
            new THREE.Vector3(0, 1, 0),
            direction.normalize()
        );

        return object;
    }

    function group(parent) {
        const object = new THREE.Group();
        parent.add(object);
        return object;
    }

    const red = 0xef5148;
    const black = 0x17212c;
    const steel = 0xa9b8c8;
    const skin = 0xc9906e;

    const bike = group(root);

    for (const x of [-.78, .78]) {

        mesh(bike,
            new THREE.TorusGeometry(.32, .095, 14, 32),
            black, x, .42, 0
        );

        const hub = mesh(bike,
            new THREE.CylinderGeometry(.19, .19, .12, 24),
            steel, x, .42, 0, .8
        );

        hub.rotation.x = Math.PI / 2;

        for (let i = 0; i < 5; i++) {
            const angle = i * Math.PI * 2 / 5;

            tube(
                bike,
                [x, .42, .07],
                [
                    x + Math.cos(angle) * .23,
                    .42 + Math.sin(angle) * .23,
                    .07
                ],
                .025, steel, .7
            );
        }

        sphere(bike, .36, x, .62, 0, red, [1, .32, .65]);
    }

    sphere(bike, .57, -.28, .76, 0, red, [1.2, .55, .53]);

    box(bike, 1.15, .10, .39,
        .04, .54, 0, 0x303c48);

    sphere(bike, .37, -.31, 1.03, 0,
        black, [1.2, .23, .6]);

    sphere(bike, .36, .66, .92, 0,
        red, [.65, 1.15, .66]);

    for (const z of [-.13, .13]) {
        tube(bike, [.78, .42, z],
            [.55, 1.26, z], .045, steel, .8);
    }

    tube(bike, [.52, 1.27, -.32],
        [.52, 1.27, .32], .045, black);

    sphere(bike, .15, .88, 1.04, 0,
        0xfff3cf, [.32, .8, 1.1]);

    box(bike, .07, .14, .24,
        -.91, .88, 0, 0xff3434);

    const bag = group(bike);
    bag.position.set(-.83, 1.24, 0);

    box(bag, .62, .60, .66, 0, 0, 0, red);
    box(bag, .65, .055, .69, 0, .31, 0, 0xff8172);
    box(bag, .64, .065, .68, 0, .19, 0, 0x262f40);
    box(bag, .26, .18, .015, 0, .02, .34, 0xffffff);

    function helmet(parent, x, y, z) {
        sphere(parent, .205, x, y, z, red);
        sphere(parent, .175, x + .11, y - .025, z,
            0x202f43, [.62, .65, 1]);
    }

    const seated = group(root);

    sphere(seated, .28, -.16, 1.37, 0,
        red, [.75, 1.3, .85]);

    helmet(seated, -.02, 1.89, 0);

    for (const side of [-1, 1]) {
        const z = side * .17;

        tube(seated, [-.15, 1.55, z],
            [.16, 1.39, side * .27], .075, red);

        tube(seated, [.16, 1.39, side * .27],
            [.52, 1.27, side * .30], .06, skin);

        tube(seated, [-.24, 1.08, z],
            [.29, .78, z], .095, black);

        tube(seated, [.29, .78, z],
            [.05, .56, z], .08, black);

        box(seated, .25, .11, .17,
            .10, .57, z, 0x111827);
    }

    const standing = group(root);
    standing.position.set(-.15, 0, .73);

    sphere(standing, .25, 0, 1.18, 0,
        red, [.75, 1.4, .9]);

    helmet(standing, 0, 1.77, 0);

    for (const side of [-1, 1]) {
        const z = side * .13;

        tube(standing, [0, .92, z],
            [0, .52, z], .085, black);

        tube(standing, [0, .52, z],
            [0, .12, z], .075, black);

        box(standing, .24, .12, .19,
            .055, .07, z, black);

        tube(standing, [0, 1.40, side * .24],
            [0, 1.04, side * .28], .072, red);

        tube(standing, [0, 1.04, side * .28],
            [.06, .85, side * .27], .06, skin);
    }

    const sprites = { riding: [], parked: [] };

    try {
        for (let i = 0; i < 8; i++) {

            root.rotation.y = i * Math.PI / 4;

            seated.visible = true;
            standing.visible = false;

            renderer.render(scene, camera);
            sprites.riding.push(
                renderer.domElement.toDataURL("image/png")
            );

            seated.visible = false;
            standing.visible = true;

            renderer.render(scene, camera);
            sprites.parked.push(
                renderer.domElement.toDataURL("image/png")
            );
        }

        cachedSprites = sprites;

        return sprites;
    } finally {
        scene.traverse(object => object.geometry?.dispose());
        materials.forEach(item => item.dispose());
        renderer.dispose();
        renderer.forceContextLoss();
    }
}