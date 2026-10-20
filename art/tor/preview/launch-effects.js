import * as T from 'three';

// Browser presentation of the mod's existing three-stage VLS particle recipe.
// PNGs are byte-for-byte copies. This is not the Minecraft particle engine.
export async function createLaunchEffects(scene, model) {
  const config = await (await fetch('../model-original/launch_fx.json?rev=mod6')).json();
  const manifest = await (await fetch('../model-original/particle_sequences.json?rev=mod6')).json();
  const loader = new T.TextureLoader();
  const sequences = {};
  await Promise.all(Object.entries(manifest.sequences).map(async ([name, spec]) => {
    const textures = new Array(spec.frames.length);
    let cursor = 0;
    await Promise.all(Array.from({length: 4}, async () => {
      while (cursor < spec.frames.length) {
        const i = cursor++;
        textures[i] = await loader.loadAsync('../model-original/' + spec.frames[i]);
      }
    }));
    for (const texture of textures) {
      texture.magFilter = T.NearestFilter;
      texture.minFilter = T.NearestFilter;
      texture.generateMipmaps = false;
      texture.colorSpace = T.SRGBColorSpace;
    }
    sequences[name] = {...spec, textures};
  }));
  const group = new T.Group();
  group.name = 'mod_vls_particle_preview';
  scene.add(group);
  const sprites = [];
  for (let i = 0; i < 320; i++) {
    const sprite = new T.Sprite(new T.SpriteMaterial({transparent: true, opacity: 0,
      depthWrite: false, color: 0xffffff, toneMapped: false}));
    sprite.visible = false;
    group.add(sprite);
    sprites.push(sprite);
  }
  const light = new T.PointLight(0xffa749, 0, 4, 2);
  group.add(light);
  const rest = new Map();
  for (let i = 1; i <= 8; i++) rest.set(i, model.getObjectByName('missile_' + i).position.clone());
  const axis = new T.Vector3(1, 0, 0), quaternion = new T.Quaternion();
  const offset = new T.Vector3(), position = new T.Vector3();
  function sample(t, missile, cell, behind = 0) {
    const frame = Math.max(0, Math.min(config.times.length - 1, t * config.sample_rate));
    const a = Math.floor(frame), b = Math.min(a + 1, config.times.length - 1), u = frame - a;
    quaternion.setFromAxisAngle(axis, T.MathUtils.lerp(config.angles[a], config.angles[b], u));
    position.fromArray(config.positions[a]);offset.fromArray(config.positions[b]);
    position.lerp(offset, u).add(rest.get(cell));
    offset.set(0, -behind, 0).applyQuaternion(quaternion);position.add(offset);
    return missile.parent.localToWorld(position.clone());
  }
  let slot = 0;
  function particle(name, origin, age, seed, size, fade, velocity) {
    const spec = sequences[name];
    if (age < 0 || age >= spec.lifetime || slot >= sprites.length) return;
    const sprite = sprites[slot++], ticks = Math.floor(age * 20);
    // Same SpriteSet.get numerator and divisor as the existing Java particle.
    const numerator = (Math.floor(ticks / spec.frame_ticks) % spec.frame_divisor) + 1;
    const frame = Math.min(spec.textures.length - 1,
      Math.floor(numerator * (spec.textures.length - 1) / spec.frame_divisor));
    sprite.material.map = spec.textures[frame];
    sprite.material.color.setHex(spec.fullbright ? 0xffffff : 0xe3e8e6);
    const appear = T.MathUtils.smoothstep(age, 0, spec.fullbright ? .018 : .08);
    const disappear = 1 - T.MathUtils.smoothstep(age / spec.lifetime, .6, 1);
    sprite.material.opacity = (spec.fullbright ? .95 : .66) * appear * disappear * fade;
    sprite.position.copy(origin);
    const drag = (1 - Math.exp(-age * 1.6)) / 1.6;
    if (velocity) sprite.position.addScaledVector(velocity, drag);
    sprite.position.y -= spec.fullbright ? .008 * age * age : .015 * age * age;
    const growth = spec.fullbright ? (1 - .6 * age / spec.lifetime) : (.28 + .72 * T.MathUtils.smoothstep(age, 0, .8));
    sprite.scale.setScalar(size * growth);sprite.material.rotation = 0;sprite.visible = true;
  }
  function update(name, time, hold = 0) {
    for (const sprite of sprites) sprite.visible = false;
    light.intensity = 0;slot = 0;
    if (!name.startsWith('launch_')) return;
    const cell = Number(name.slice(7)), missile = model.getObjectByName('missile_' + cell);
    if (!missile) return;
    const now = time + hold, fade = 1 - T.MathUtils.smoothstep(hold, .3, 2.8);
    // Cool launch smoke first: NEWSMOKE_4, as used by bread's vertical missile.
    const mouth = sample(0, missile, cell);mouth.y += 2.73;
    for (let i = 0; i < 24; i++) {
      const age = now - (.62 + i * .025), angle = noise(i + 36) * Math.PI * 2;
      const velocity = new T.Vector3(Math.cos(angle), .15, Math.sin(angle)).multiplyScalar(.35);
      particle('newsmoke_4', mouth, age, i, 1.8 + noise(i) * .8, fade, velocity);
    }
    // Same flame + paired smoke recipe, with denser spatial preview sampling.
    for (let t = config.ignition, i = 0; t <= Math.min(time, config.duration); t += config.smoke_interval, i++) {
      const age = now - t;
      for (let side = 0; side < 2; side++) {
        const seed = i * 2 + side, origin = sample(t, missile, cell, .2 + side * .25);
        const velocity = new T.Vector3(noise(seed)-.5, noise(seed+29)-.5, noise(seed+11)-.5).multiplyScalar(.65);
        particle('newsmoke_3', origin, age, seed, 2.3 + noise(seed+4) * .8, fade, velocity);
      }
    }
    for (let t = config.ignition, i = 0; t <= Math.min(time, config.duration); t += .025, i++) {
      const origin = sample(t, missile, cell, .08);
      particle('rocketmissiletrail_4', origin, now - t, i, .38 + noise(i+3) * .08, fade);
    }
    if (time >= config.ignition && hold < .3) {
      particle('rocketmissiletrail_4', sample(time, missile, cell, .04), .06, 999, .36, fade * T.MathUtils.smoothstep(time, config.ignition, config.ignition + .18));
      light.position.copy(sample(time, missile, cell));
      light.intensity = 2.2 * T.MathUtils.smoothstep(time, config.ignition, config.ignition + .18);
    }
  }
  return {update, group, config, sequences, sprites};
}
function noise(i) {const n = Math.sin(i * 127.1 + 311.7) * 43758.5453;return n - Math.floor(n);}
