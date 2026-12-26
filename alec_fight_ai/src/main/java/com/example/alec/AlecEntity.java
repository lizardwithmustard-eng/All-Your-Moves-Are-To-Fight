package com.example.alec;

import java.util.EnumSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.neoforged.neoforge.event.EventHooks;

public class AlecEntity extends Monster {
    private int apples = 3;
    private int blocks = 64;

    public AlecEntity(EntityType<? extends AlecEntity> type, Level level) {
        super(type, level);
        setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_AXE));
        setDropChance(EquipmentSlot.MAINHAND, 0);
        setDropChance(EquipmentSlot.OFFHAND, 0);
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Monster.createMonsterAttributes()
                .add(Attributes.MAX_HEALTH, 40)
                .add(Attributes.ATTACK_DAMAGE, 6)
                .add(Attributes.MOVEMENT_SPEED, 0.3)
                .add(Attributes.FOLLOW_RANGE, 48);
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(1, new FightGoal());
        targetSelector.addGoal(1, new HurtByTargetGoal(this));
        targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, true));
    }

    @Override
    public boolean removeWhenFarAway(double distance) {
        return false;
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putInt("Apples", apples);
        tag.putInt("Blocks", blocks);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        if (tag.contains("Apples")) apples = tag.getInt("Apples");
        if (tag.contains("Blocks")) blocks = tag.getInt("Blocks");
    }

    private boolean place(BlockPos pos) {
        BlockState cobble = Blocks.COBBLESTONE.defaultBlockState();
        if (blocks <= 0 || !EventHooks.canEntityGrief(level(), this)
                || !level().getBlockState(pos).canBeReplaced()
                || !level().isUnobstructed(cobble, pos, CollisionContext.empty())) return false;
        level().setBlockAndUpdate(pos, cobble);
        playSound(SoundEvents.STONE_PLACE);
        swing(InteractionHand.MAIN_HAND);
        blocks--;
        return true;
    }

    // Never breaks chests and other block entities, or anything very hard such as obsidian.
    private boolean breakable(BlockPos pos) {
        BlockState state = level().getBlockState(pos);
        float hardness = state.getDestroySpeed(level(), pos);
        return !state.getCollisionShape(level(), pos).isEmpty() && !state.hasBlockEntity()
                && hardness >= 0 && hardness <= 5 && EventHooks.canEntityGrief(level(), this);
    }

    private class FightGoal extends Goal {
        private int cooldown, retreat, eating, jumpTime, stuck, mining;
        private BlockPos mineAt, pillarAt;
        private Vec3 lastPos = Vec3.ZERO;

        FightGoal() {
            setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
        }

        @Override
        public boolean canUse() {
            return getTarget() != null && getTarget().isAlive();
        }

        @Override
        public boolean requiresUpdateEveryTick() {
            return true;
        }

        @Override
        public void stop() {
            stopMining();
            retreat = eating = jumpTime = 0;
            pillarAt = null;
            setItemSlot(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
            setSprinting(false);
            getNavigation().stop();
        }

        @Override
        public void tick() {
            LivingEntity target = getTarget();
            if (target == null) return;
            getLookControl().setLookAt(target, 30, 30);
            if (cooldown > 0) cooldown--;

            if (eating > 0) { eat(); return; }
            if (retreat > 0) { runAway(target); return; }
            if (apples > 0 && getHealth() < getMaxHealth() * 0.4f) {
                stopMining();
                jumpTime = 0;
                pillarAt = null;
                retreat = 50;
                return;
            }
            if (pillarAt != null) { pillar(); return; }
            if (mineAt != null) { mine(); return; }

            boolean inReach = distanceToSqr(target) < 9 && hasLineOfSight(target);
            if (jumpTime > 0) critAttack(target, inReach);
            else if (inReach && cooldown == 0 && onGround()) {
                getJumpControl().jump();
                jumpTime = 1;
            }
            setSprinting(!inReach);
            getNavigation().moveTo(target, 1.15);
            checkStuck(target, inReach);
        }

        private void critAttack(LivingEntity target, boolean inReach) {
            jumpTime++;
            boolean falling = !onGround() && getDeltaMovement().y < 0;
            boolean landed = onGround() && jumpTime > 5; // low ceiling: plain hit
            if (!falling && !landed) return;
            if (inReach) {
                swing(InteractionHand.MAIN_HAND);
                float damage = (float) getAttributeValue(Attributes.ATTACK_DAMAGE);
                target.hurt(damageSources().mobAttack(AlecEntity.this), falling ? damage * 1.5f : damage);
                if (falling) playSound(SoundEvents.PLAYER_ATTACK_CRIT);
            }
            jumpTime = 0;
            cooldown = 20;
        }

        private void runAway(LivingEntity target) {
            retreat--;
            setSprinting(true);
            if (getNavigation().isDone()) {
                Vec3 away = DefaultRandomPos.getPosAway(AlecEntity.this, 16, 7, target.position());
                if (away != null) getNavigation().moveTo(away.x, away.y, away.z, 1.3);
            }
            // wall off the chaser once there is a little distance
            if (retreat == 15 && distanceToSqr(target) < 144) {
                BlockPos wall = blockPosition().relative(toward(target));
                place(wall);
                place(wall.above());
            }
            if (retreat == 0) {
                getNavigation().stop();
                setSprinting(false);
                setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.GOLDEN_APPLE));
                eating = 32;
            }
        }

        private void eat() {
            if (eating % 4 == 0) playSound(SoundEvents.GENERIC_EAT);
            if (--eating > 0) return;
            apples--;
            addEffect(new MobEffectInstance(MobEffects.REGENERATION, 100, 1));
            addEffect(new MobEffectInstance(MobEffects.ABSORPTION, 2400, 0));
            setItemSlot(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
        }

        private Direction toward(LivingEntity target) {
            return Direction.getNearest(target.getX() - getX(), 0, target.getZ() - getZ());
        }

        // Every second: if he hasn't moved, pillar up, mine through or bridge over.
        private void checkStuck(LivingEntity target, boolean inReach) {
            if (inReach || ++stuck < 20) return;
            stuck = 0;
            boolean moved = position().distanceToSqr(lastPos) > 1;
            lastPos = position();
            if (moved) return;

            double dx = target.getX() - getX(), dz = target.getZ() - getZ();
            if (target.getY() - getY() > 1.5 && dx * dx + dz * dz < 16) {
                BlockPos ceiling = blockPosition().above(2);
                if (breakable(ceiling)) mineAt = ceiling;
                else if (onGround() && blocks > 0) {
                    pillarAt = blockPosition();
                    getNavigation().stop();
                    getJumpControl().jump();
                    jumpTime = 0;
                }
                return;
            }
            BlockPos front = blockPosition().relative(toward(target));
            if (breakable(front.above())) mineAt = front.above();
            else if (level().getBlockState(front.below()).canBeReplaced()) place(front.below());
            else if (breakable(front)) mineAt = front;
        }

        private void pillar() {
            if (getY() >= pillarAt.getY() + 1) {
                place(pillarAt);
                pillarAt = null;
            } else if (onGround() && ++stuck > 10) {
                pillarAt = null; // jump failed
                stuck = 0;
            }
        }

        private void mine() {
            if (!breakable(mineAt) || mineAt.distToCenterSqr(position()) > 16) {
                stopMining();
                return;
            }
            getNavigation().stop();
            int needed = 10 + (int) (level().getBlockState(mineAt).getDestroySpeed(level(), mineAt) * 15);
            if (++mining % 5 == 0) swing(InteractionHand.MAIN_HAND);
            level().destroyBlockProgress(getId(), mineAt, mining * 10 / needed);
            if (mining >= needed) {
                level().destroyBlock(mineAt, true, AlecEntity.this);
                stopMining();
            }
        }

        private void stopMining() {
            if (mineAt != null) level().destroyBlockProgress(getId(), mineAt, -1);
            mineAt = null;
            mining = 0;
        }
    }
}
