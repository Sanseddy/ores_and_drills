package dev.world.block.entity.drill;

import dev.world.block.entity.AbstractDrillBlockEntity;
import java.util.Map;
import software.bernie.geckolib.animation.AnimationController;
import software.bernie.geckolib.animation.AnimationState;
import software.bernie.geckolib.animation.PlayState;
import software.bernie.geckolib.animation.RawAnimation;
import software.bernie.geckolib.animation.state.BoneSnapshot;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.model.GeoModel;

/**
 * Loops {@code drill_work} and drives it through a {@link DrillAnimationClock}, so the bit spins up
 * and coasts down smoothly instead of snapping or resetting. GeckoLib multiplies elapsed time by
 * the animation speed, so feeding the controller a clock that stops advancing keeps the drill on
 * its last visible frame until the next start.
 */
public final class DrillAnimationController extends AnimationController<AbstractDrillBlockEntity> {
    private static final RawAnimation DRILL_WORK = RawAnimation.begin().thenLoop("drill_work");

    private final AbstractDrillBlockEntity drill;
    private final DrillAnimationClock clock = new DrillAnimationClock();

    public DrillAnimationController(AbstractDrillBlockEntity drill) {
        super(
                drill,
                "controller",
                0,
                state -> {
                    state.setAndContinue(DRILL_WORK);
                    return PlayState.CONTINUE;
                });
        this.drill = drill;
    }

    @Override
    public void process(
            GeoModel<AbstractDrillBlockEntity> model,
            AnimationState<AbstractDrillBlockEntity> state,
            Map<String, GeoBone> bones,
            Map<String, BoneSnapshot> snapshots,
            double seekTime,
            boolean crashWhenCantFindBone) {
        super.process(
                model,
                state,
                bones,
                snapshots,
                clock.advance(seekTime, drill.isActive(), drill.animationOreResistance()),
                crashWhenCantFindBone);
    }
}
