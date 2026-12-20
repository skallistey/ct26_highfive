package custom.L2HubRespectTest;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import java.util.logging.Level;
import java.util.logging.Logger;

import org.l2jmobius.commons.threads.ThreadPool;
import org.l2jmobius.gameserver.ai.Intention;
import org.l2jmobius.gameserver.config.custom.PhantomHuntersConfig;
import org.l2jmobius.gameserver.data.xml.NpcData;
import org.l2jmobius.gameserver.entity.Location;
import org.l2jmobius.gameserver.entity.World;
import org.l2jmobius.gameserver.entity.WorldObject;
import org.l2jmobius.gameserver.entity.actor.Creature;
import org.l2jmobius.gameserver.entity.actor.Player;
import org.l2jmobius.gameserver.entity.actor.enums.npc.AISkillScope;
import org.l2jmobius.gameserver.entity.actor.enums.npc.AIType;
import org.l2jmobius.gameserver.entity.actor.instance.Monster;
import org.l2jmobius.gameserver.entity.actor.templates.NpcTemplate;
import org.l2jmobius.gameserver.entity.groups.Party;
import org.l2jmobius.gameserver.entity.groups.PartyDistributionType;
import org.l2jmobius.gameserver.entity.item.Weapon;
import org.l2jmobius.gameserver.entity.item.enums.ItemProcessType;
import org.l2jmobius.gameserver.entity.item.instance.Item;
import org.l2jmobius.gameserver.entity.itemcontainer.Inventory;
import org.l2jmobius.gameserver.entity.itemcontainer.PlayerInventory;
import org.l2jmobius.gameserver.entity.zone.ZoneId;
import org.l2jmobius.gameserver.geoengine.GeoEngine;
import org.l2jmobius.gameserver.managers.phantom.HuntSpotData;
import org.l2jmobius.gameserver.managers.phantom.HuntSpotData.HuntSpot;
import org.l2jmobius.gameserver.managers.phantom.PhantomHunterManager;
import org.l2jmobius.gameserver.managers.phantom.PhantomManager;
import org.l2jmobius.gameserver.mechanics.script.Quest;
import org.l2jmobius.gameserver.mechanics.skill.Skill;
import org.l2jmobius.gameserver.taskmanagers.AutoPlayTaskManager;

/**
 * L2Hub: самопроверка вежливой охоты автобоя на High Five, только на копии базы: {@code HuntersSelfTest = RESPECT} в PhantomHunters.ini.<br>
 * Охотник играет игрока на настоящем AutoPlayTaskManager, мобы ставятся на расчищенном месте: свой моб, чужой моб, моб партии, самобаф в простое. Потом замер по всей толпе охотников. Итог — строки в логе.
 * @author L2Hub
 */
public class L2HubRespectTest
{
	private static final Logger LOGGER = Logger.getLogger(L2HubRespectTest.class.getName());
	private static final String TAG = "L2HubRespectTest: SelfTest RESPECT: ";
	private static final int BUFFER_MOB = 20495; // Turek Orc Warlord: Ultimate Buff в простое, на нём баг и нашли.
	private static final int AUTO_ATTACK_ACTION = 2;
	private static final int LOOT_ITEM = 1864; // Stem: обычный материал, в списке игнора автоподбора его нет.
	private static final int CROSSBOW_ITEM = 9212; // Field Gun: D, первый купленный арбалет у варденов мира.
	private static final int BOLT_ITEM = 9633; // Bone Bolt: D.
	private static final int SOAK_SAMPLES = 30;
	private static final long SOAK_STEP = 10000;
	private static final Object SELF = new Object();
	private static final long STARTED = System.currentTimeMillis();
	private static int _ok;
	private static int _wrong;
	private static int _plainMob;
	private static Player _hero;
	private static Player _other;
	private static Location _arena;

	public static void main(String[] args)
	{
		if ("RESPECT".equalsIgnoreCase(PhantomHuntersConfig.HUNTERS_SELF_TEST))
		{
			ThreadPool.schedule(L2HubRespectTest::start, 60000);
		}
	}

	private static void start()
	{
		final Player strongest = strongest(free());
		if (((free().size() < 60) || (strongest == null) || (strongest.getLevel() < 20)) && ((System.currentTimeMillis() - STARTED) < (12 * 60000L)))
		{
			ThreadPool.schedule(L2HubRespectTest::start, 15000);
			return;
		}
		try
		{
			final List<Player> spare = free();
			LOGGER.info(TAG + "free hunters " + spare.size() + ".");
			_hero = strongest(spare);
			spare.remove(_hero);
			_other = pick(spare, p -> (p.getLevel() >= 10) && !p.hasSummon());
			_plainMob = plainMob();
			if ((_hero == null) || (_other == null) || (_plainMob == 0))
			{
				check("cast: hero " + _hero + ", other " + _other + ", plain mob " + _plainMob, false);
				LOGGER.info(TAG + "done: " + _ok + " ok, " + _wrong + " wrong.");
				return;
			}
			LOGGER.info(TAG + "hero " + _hero.getName() + " (" + _hero.getPlayerClass() + ", " + _hero.getLevel() + "), other " + _other.getName() + " (" + _other.getLevel() + "), plain mob " + _plainMob + " " + NpcData.getInstance().getTemplate(_plainMob).getName() + ".");
			park(_hero);
			park(_other);
			arena();

			// Свободный моб или бьёт нашего: автобой бьёт.
			scene("free mob, target empty", null, null, true, true);
			scene("idle mob, target itself", null, SELF, true, true);
			scene("hits hero, target itself", _hero, SELF, true, true);
			scene("hits hero, target empty", _hero, null, true, true);
			scene("hits hero, old target on another", _hero, _other, true, true);
			// Занят другим: не трогает, как бы ни лежало поле цели.
			scene("hits another, target on him", _other, _other, true, false);
			scene("hits another, target itself", _other, SELF, true, false);
			scene("hits another, target empty", _other, null, true, false);
			// Галочка снята: как и раньше, бьёт всё.
			scene("hits another, respectful off", _other, _other, false, true);
			// Партия бьёт одного моба.
			_hero.setParty(new Party(_hero, PartyDistributionType.FINDERS_KEEPERS));
			_other.joinParty(_hero.getParty());
			check("party: hero and other together", _hero.isInParty() && _hero.getParty().containsPlayer(_other));
			scene("hits party member, target empty", _other, null, true, true);
			scene("hits party member, target itself", _other, SELF, true, true);
			_other.leaveParty();
			_hero.leaveParty();

			loot("foreign drop beside the hero, a mob hits him", true, true);
			loot("own drop beside the hero, a mob hits him", false, true);
			lootAlone("foreign drop beside the hero, nobody hits him", true);
			lootAlone("own drop beside the hero, nobody hits him", false);
			crossbow();

			natural();
			LOGGER.info(TAG + "others near the arena at the end: " + near(_arena, 2500) + ".");
			soak();
			LOGGER.info(TAG + "done: " + _ok + " ok, " + _wrong + " wrong.");
		}
		catch (Throwable e)
		{
			LOGGER.log(Level.WARNING, TAG + "failed: " + e, e);
		}
	}

	private static void check(String what, boolean good)
	{
		if (good)
		{
			_ok++;
			LOGGER.info(TAG + "ok " + what);
		}
		else
		{
			_wrong++;
			LOGGER.warning(TAG + "WRONG " + what);
		}
	}

	private static List<Player> free()
	{
		final List<Player> out = new ArrayList<>();
		for (Player p : World.getPlayers())
		{
			if (PhantomManager.getInstance().isPhantom(p) && !p.isDead() && !p.isRegisteredOnEvent() && !p.isOnEvent() && !p.isInOlympiadMode() && !p.isInStoreMode() && !p.isInParty())
			{
				out.add(p);
			}
		}
		Collections.shuffle(out);
		return out;
	}

	private static Player pick(List<Player> spare, Predicate<Player> test)
	{
		for (Player p : spare)
		{
			if (test.test(p))
			{
				spare.remove(p);
				return p;
			}
		}
		return null;
	}

	/**
	 * Бьёт рукой или мечом: стрелы и касты сюда не лезут, урон по мобу виден сразу.
	 */
	private static boolean canPunch(Player p)
	{
		final Weapon weapon = p.getActiveWeaponItem();
		return !p.isMageClass() && !p.hasSummon() && ((weapon == null) || !weapon.getItemType().isRanged());
	}

	/**
	 * Самый сильный из тех, кто годится в герои: баф Turek Orc Warlord слабого убьёт раньше, чем его подлечат.
	 */
	private static Player strongest(List<Player> spare)
	{
		Player best = null;
		for (Player p : spare)
		{
			if (canPunch(p) && ((best == null) || (p.getLevel() > best.getLevel())))
			{
				best = p;
			}
		}
		return best;
	}

	/**
	 * Моб без умений и без агрессии: сам поле цели не тронет и к чужому не полезет.
	 */
	private static int plainMob()
	{
		for (int id = 20000; id < 21000; id++)
		{
			final NpcTemplate template = NpcData.getInstance().getTemplate(id);
			if ((template != null) && template.isType("Monster") && (template.getLevel() >= 15) && (template.getLevel() <= 30) && !template.isAggressive() && (template.getAIType() == AIType.FIGHTER) && noSkills(template))
			{
				return id;
			}
		}
		return 0;
	}

	private static boolean noSkills(NpcTemplate template)
	{
		for (AISkillScope scope : AISkillScope.values())
		{
			if (!template.getAISkills(scope).isEmpty())
			{
				return false;
			}
		}
		return true;
	}

	/**
	 * Снять с охотников, иначе уйдёт качаться.
	 */
	private static void park(Player player) throws Exception
	{
		final Field hunters = PhantomHunterManager.class.getDeclaredField("_hunters");
		hunters.setAccessible(true);
		((Map<?, ?>) hunters.get(PhantomHunterManager.getInstance())).remove(player.getName().toLowerCase());
		AutoPlayTaskManager.getInstance().stopAutoPlay(player);
		player.stopMove(null);
		player.abortAttack();
		player.abortCast();
		player.setTarget(null);
		player.setPvpFlag(0);
		player.setKarma(0);
		if (player.isSitting())
		{
			player.standUp();
			Thread.sleep(3000);
		}
	}

	/**
	 * Спот, где сейчас никого нет и нет стенок вокруг, вне мира городов. Его мобы убираются без возрождения: копия базы.
	 */
	private static void arena() throws Exception
	{
		final List<HuntSpot> spots = new ArrayList<>(HuntSpotData.getInstance().getSpots());
		Collections.shuffle(spots);
		for (HuntSpot spot : spots)
		{
			final Location entry = spot.entry;
			if ((near(entry, 4000) > 0) || !open(entry))
			{
				continue;
			}
			_hero.teleToLocation(entry);
			Thread.sleep(3500);
			if (_hero.isInsideZone(ZoneId.PEACE))
			{
				continue;
			}
			_arena = entry;
			int gone = 0;
			for (Monster monster : World.getVisibleObjectsInRange(_hero, Monster.class, 2500))
			{
				if (monster.getSpawn() != null)
				{
					monster.getSpawn().stopRespawn();
				}
				monster.deleteMe();
				gone++;
			}
			LOGGER.info(TAG + "arena: " + spot.name + " " + entry.getX() + " " + entry.getY() + " " + entry.getZ() + ", mobs removed " + gone + ".");
			return;
		}
		throw new IllegalStateException("no empty open spot");
	}

	private static boolean open(Location at)
	{
		final GeoEngine geo = GeoEngine.getInstance();
		for (int[] step : new int[][]
		{
			{ 300, 0 },
			{ 0, 300 },
			{ 150, 150 }
		})
		{
			if (!geo.canMoveToTarget(at.getX(), at.getY(), at.getZ(), at.getX() + step[0], at.getY() + step[1], at.getZ(), 0))
			{
				return false;
			}
		}
		return true;
	}

	/**
	 * Сколько чужих живых игроков около точки: герои не считаются.
	 */
	private static int near(Location at, int range)
	{
		int count = 0;
		for (Player p : World.getPlayers())
		{
			if ((p != _hero) && (p != _other) && (p.calculateDistance2D(at) < range))
			{
				count++;
			}
		}
		return count;
	}

	private static void stand(Player player, int dx, int dy)
	{
		final int x = _arena.getX() + dx;
		final int y = _arena.getY() + dy;
		player.teleToLocation(new Location(x, y, GeoEngine.getInstance().getHeight(x, y, _arena.getZ())));
	}

	private static Monster spawn(int id, int dx, int dy)
	{
		final int x = _arena.getX() + dx;
		final int y = _arena.getY() + dy;
		return Quest.addSpawn(id, x, y, GeoEngine.getInstance().getHeight(x, y, _arena.getZ()), 0).asMonster();
	}

	private static void play(boolean respectful)
	{
		_hero.getAutoPlaySettings().setNextTargetMode(1);
		_hero.getAutoPlaySettings().setShortRange(false);
		_hero.getAutoPlaySettings().setRespectfulHunting(respectful);
		_hero.getAutoPlaySettings().setPickup(false);
		_hero.getAutoUseSettings().getAutoActions().add(AUTO_ATTACK_ACTION);
		AutoPlayTaskManager.getInstance().startAutoPlay(_hero);
	}

	private static void rest(Monster mob) throws Exception
	{
		AutoPlayTaskManager.getInstance().stopAutoPlay(_hero);
		_hero.abortAttack();
		_hero.abortCast();
		_hero.setTarget(null);
		_hero.getAI().setIntentionIdle();
		_other.setTarget(null);
		mob.deleteMe();
		Thread.sleep(500);
	}

	/**
	 * Следить за мобом: он в цели героя и после этого теряет здоровье, или, для чужого моба, герой уже собрался его бить. Одного здоровья мало: оно падает и без автобоя, когда моб сам бьёт героя.
	 * @return {@code true}, если бил
	 */
	private static boolean hit(Monster mob, long millis, boolean intentCounts) throws Exception
	{
		final long end = System.currentTimeMillis() + millis;
		double peak = mob.getCurrentHp();
		boolean aimed = false;
		while (System.currentTimeMillis() < end)
		{
			Thread.sleep(300);
			_hero.setCurrentHp(_hero.getMaxHp());
			_other.setCurrentHp(_other.getMaxHp());
			aimed |= _hero.getTarget() == mob;
			final double hp = mob.getCurrentHp();
			if (aimed && (mob.isDead() || (hp < (peak - 1))))
			{
				return true;
			}
			peak = aimed ? Math.max(peak, hp) : hp;
			if (intentCounts && (aimed || ((_hero.getAI().getIntention() == Intention.ATTACK) && (_hero.getAI().getAttackTarget() == mob))))
			{
				return true;
			}
		}
		return false;
	}

	private static String state(Monster mob)
	{
		final WorldObject target = mob.getTarget();
		final Creature attack = mob.getAI().getAttackTarget();
		return "intention " + mob.getAI().getIntention() + ", fights " + (attack == null ? "-" : attack == _hero ? "hero" : attack == _other ? "other" : attack.getName()) + ", target " + (target == null ? "-" : target == mob ? "itself" : target == _hero ? "hero" : target == _other ? "other" : target.getName());
	}

	/**
	 * Один случай: поставить моба, настроить кого он бьёт и что лежит в поле цели, включить автобой и посмотреть.
	 * @param what имя случая
	 * @param victim кого моб бьёт, null — никого
	 * @param field что в поле цели: {@link #SELF}, игрок или null
	 * @param respectful галочка вежливой охоты
	 * @param want должен ли герой бить
	 */
	private static void scene(String what, Player victim, Object field, boolean respectful, boolean want) throws Exception
	{
		stand(_hero, 0, 0);
		stand(_other, 0, 240);
		Thread.sleep(3500);
		final Monster mob = spawn(_plainMob, 120, 0);
		if (victim != null)
		{
			mob.addDamageHate(victim, 0, 1000);
			mob.getAI().setIntentionAttack(victim);
			Thread.sleep(1500);
		}
		mob.setTarget(field == SELF ? mob : (WorldObject) field);
		final String before = state(mob);
		final boolean sees = GeoEngine.getInstance().canSeeTarget(_hero, mob);
		play(respectful);
		final boolean hit = hit(mob, want ? 20000 : 12000, !want);
		check(what + ": hero " + (hit ? "attacked" : "left it alone") + " [" + before + ", in sight " + sees + "]", hit == want);
		rest(mob);
	}

	/**
	 * Положить дроп рядом с героем: свой или чужой, как с убитого моба, под защитой на 15 с.
	 */
	private static Item drop(Monster from, boolean foreign)
	{
		return from.dropItem(foreign ? _other : _hero, LOOT_ITEM, 1);
	}

	/**
	 * Дроп рядом, моб бьёт героя: сначала моб, хоть дроп и свой. Автобой с подбором, как у охотников.
	 */
	private static void loot(String what, boolean foreign, boolean respectful) throws Exception
	{
		stand(_hero, 0, 0);
		stand(_other, 0, 240);
		Thread.sleep(3500);
		final Monster mob = spawn(_plainMob, 120, 0);
		mob.addDamageHate(_hero, 0, 1000);
		mob.getAI().setIntentionAttack(_hero);
		Thread.sleep(1500);
		final Item item = drop(mob, foreign);
		play(respectful);
		_hero.getAutoPlaySettings().setPickup(true);
		final boolean hit = hit(mob, 12000, false);
		final boolean waits = item.isSpawned();
		check(what + ": hero " + (hit ? "attacked the mob" : "did not attack the mob") + ", item " + (waits ? "still on the ground" : "taken first") + " [" + state(mob) + "]", hit && waits);
		rest(mob);
		sweep(item);
	}

	/**
	 * Дроп рядом, никто не бьёт: свой поднимает, чужой не трогает, пока защита не кончилась, и не стоит на нём без дела: герой волен идти к мобу.
	 */
	private static void lootAlone(String what, boolean foreign) throws Exception
	{
		stand(_hero, 0, 0);
		stand(_other, 0, 240);
		Thread.sleep(3500);
		final Monster source = spawn(_plainMob, 40, 0);
		final Item item = drop(source, foreign);
		source.deleteMe();
		final Monster mob = spawn(_plainMob, 500, 0);
		play(true);
		_hero.getAutoPlaySettings().setPickup(true);
		if (foreign)
		{
			final boolean hit = hit(mob, 12000, false);
			check(what + ": hero went on hunting, item " + (item.isSpawned() ? "left alone" : "TAKEN") + " [" + state(mob) + "]", hit && item.isSpawned());
		}
		else
		{
			final long end = System.currentTimeMillis() + 8000;
			while (item.isSpawned() && (System.currentTimeMillis() < end))
			{
				Thread.sleep(300);
			}
			check(what + ": hero took it", !item.isSpawned());
		}
		rest(mob);
		sweep(item);
	}

	private static void sweep(Item item)
	{
		_hero.getAutoPlaySettings().setPickup(false);
		if (item.isSpawned())
		{
			item.decayMe();
		}
	}

	/**
	 * Как поход арбалетчика в город: новый арбалет надет раньше, чем куплены болты, левая рука пуста, болты в сумке. Автобой обязан зарядить их и стрелять, а не стоять с мобом в цели.
	 */
	private static void crossbow() throws Exception
	{
		stand(_hero, 0, 0);
		stand(_other, 0, 240);
		Thread.sleep(3500);
		final PlayerInventory bag = _hero.getInventory();
		final Item oldWeapon = bag.getPaperdollItem(Inventory.PAPERDOLL_RHAND);
		final Item oldLeft = bag.getPaperdollItem(Inventory.PAPERDOLL_LHAND);
		final Item gun = bag.addItem(ItemProcessType.REWARD, CROSSBOW_ITEM, 1, _hero, null);
		bag.equipItem(gun);
		final Item bolts = bag.addItem(ItemProcessType.REWARD, BOLT_ITEM, 200, _hero, null);
		final boolean empty = bag.getPaperdollItem(Inventory.PAPERDOLL_LHAND) == null;
		final Monster mob = spawn(_plainMob, 300, 0);
		play(true);
		final boolean hit = hit(mob, 12000, false);
		final Item left = bag.getPaperdollItem(Inventory.PAPERDOLL_LHAND);
		check("crossbow, bolts only in the bag: left hand " + (empty ? "empty" : "NOT EMPTY") + " at first, then " + (left == null ? "empty" : left.getName()) + ", hero " + (hit ? "shoots" : "stands") + " [" + state(mob) + "]", empty && hit && (left != null) && (left.getId() == BOLT_ITEM));
		rest(mob);
		bag.unEquipItemInSlot(Inventory.PAPERDOLL_RHAND);
		bag.destroyItem(ItemProcessType.NONE, gun, _hero, null);
		bag.destroyItem(ItemProcessType.NONE, bolts, _hero, null);
		if (oldWeapon != null)
		{
			bag.equipItem(oldWeapon);
		}
		if (oldLeft != null)
		{
			bag.equipItem(oldLeft);
		}
	}

	/**
	 * Как было у автора: моб сам бафнулся в простое настоящим ИИ, потом к нему подошёл автобой.
	 */
	private static void natural() throws Exception
	{
		stand(_hero, 1300, 0);
		stand(_other, 1300, 240);
		final Monster mob = spawn(BUFFER_MOB, 0, 0);
		final List<org.l2jmobius.gameserver.mechanics.skill.Skill> buffs = mob.getTemplate().getAISkills(AISkillScope.BUFF);
		if (buffs.isEmpty())
		{
			check("natural: mob " + BUFFER_MOB + " has a buff", false);
			mob.deleteMe();
			return;
		}
		final int buff = buffs.get(0).getId();
		final long end = System.currentTimeMillis() + 240000;
		while (!mob.isAffectedBySkill(buff) && (System.currentTimeMillis() < end))
		{
			Thread.sleep(500);
		}
		final long waited = (240000 - (end - System.currentTimeMillis())) / 1000;
		final boolean buffed = mob.isAffectedBySkill(buff);
		check("natural: the mob buffed itself in idle after " + waited + " s", buffed);
		if (!buffed)
		{
			mob.deleteMe();
			return;
		}
		Thread.sleep(3000);
		check("natural: the buff stays and the mob's target is not itself [" + state(mob) + "]", mob.isAffectedBySkill(buff) && (mob.getTarget() != mob));
		stand(_hero, mob.getX() - _arena.getX() - 120, mob.getY() - _arena.getY());
		Thread.sleep(3500);
		play(true);
		final boolean hit = hit(mob, 20000, false);
		check("natural: hero attacked the self-buffed mob [" + state(mob) + "]", hit);
		rest(mob);
	}

	/**
	 * Почему автобой не кастует: те же условия, что AutoUseTaskManager.canUseMagic.
	 */
	private static String autoSkills(Player hunter)
	{
		final StringBuilder sb = new StringBuilder();
		for (Integer id : hunter.getAutoUseSettings().getAutoSkills())
		{
			final Skill skill = hunter.getKnownSkill(id);
			if (skill == null)
			{
				sb.append(id).append(" unknown; ");
				continue;
			}
			sb.append(skill.getName()).append(": mp ").append(skill.getMpInitialConsume() + skill.getMpConsume()).append(", disabled ").append(hunter.isSkillDisabled(skill)).append(", condition ").append(skill.checkCondition(hunter, hunter.getTarget(), false)).append("; ");
		}
		return sb.toString();
	}

	private static Creature fightsWith(Monster mob)
	{
		if (!mob.hasAI() || (mob.getAI().getIntention() != Intention.ATTACK))
		{
			return null;
		}
		final Creature victim = mob.getAI().getAttackTarget();
		return (victim != null) && !victim.isAlikeDead() ? victim : null;
	}

	private static boolean mine(Player hunter, Creature victim)
	{
		final Player owner = victim.asPlayer();
		return (owner == hunter) || ((hunter.getParty() != null) && hunter.getParty().containsPlayer(owner));
	}

	/**
	 * Замер по всей толпе: сколько раз охотник бьёт моба, занятого чужим, и сколько раз стоит, пока его бьют. Ничего не меняет. Сравнивается между сборками.
	 */
	private static void soak() throws Exception
	{
		long hunters = 0;
		long fights = 0;
		long steals = 0;
		long beaten = 0;
		long stands = 0;
		long servitorOnly = 0;
		long standsServitor = 0;
		long standsCaster = 0;
		long standsLoot = 0;
		long standsOther = 0;
		long idle = 0;
		long idleSelf = 0;
		long idleStale = 0;
		for (int i = 0; i < SOAK_SAMPLES; i++)
		{
			Thread.sleep(SOAK_STEP);
			final java.util.Set<Integer> seen = new java.util.HashSet<>();
			for (Player hunter : World.getPlayers())
			{
				if (!PhantomManager.getInstance().isPhantom(hunter) || !hunter.isAutoPlaying() || hunter.isDead() || !hunter.getAutoPlaySettings().isRespectfulHunting())
				{
					continue;
				}
				hunters++;
				final Intention intention = hunter.getAI().getIntention();
				final Creature target = hunter.getAI().getAttackTarget();
				if ((intention == Intention.ATTACK) && (target != null) && target.isMonster())
				{
					fights++;
					final Creature victim = fightsWith(target.asMonster());
					if ((victim != null) && victim.isPlayable() && !mine(hunter, victim))
					{
						steals++;
					}
				}
				boolean underAttack = false;
				boolean bodyHit = false;
				for (Monster mob : World.getVisibleObjectsInRange(hunter, Monster.class, 400))
				{
					if (mob.isAlikeDead())
					{
						continue;
					}
					final Creature victim = fightsWith(mob);
					underAttack |= (victim != null) && victim.isPlayable() && (victim.asPlayer() == hunter) && (hunter.calculateDistance2D(mob) < 200);
					bodyHit |= (victim == hunter) && (hunter.calculateDistance2D(mob) < 200);
					if ((victim == null) && seen.add(mob.getObjectId()))
					{
						idle++;
						final WorldObject field = mob.getTarget();
						if (field == mob)
						{
							idleSelf++;
						}
						else if (field != null)
						{
							idleStale++;
						}
					}
				}
				if (underAttack)
				{
					beaten++;
					if (!bodyHit)
					{
						servitorOnly++;
					}
					if ((intention != Intention.ATTACK) && (intention != Intention.CAST) && !hunter.isAttackingNow() && !hunter.isCastingNow() && !hunter.isMoving() && !hunter.isSitting())
					{
						stands++;
						// Почему стоит: бьют только слугу, маг между кастами, рядом дроп (подбор идёт раньше поиска цели), остальное — и кто это, в лог.
						if (!bodyHit)
						{
							standsServitor++;
						}
						else if (!hunter.getAutoUseSettings().getAutoActions().contains(AUTO_ATTACK_ACTION))
						{
							standsCaster++;
							if ((standsCaster % 20) == 1)
							{
								LOGGER.info(TAG + "soak: " + hunter.getName() + " (" + hunter.getLevel() + " " + hunter.getPlayerClass() + ") casts nothing, mp " + (int) hunter.getCurrentMp() + " of " + hunter.getMaxMp() + ", target " + (hunter.getTarget() == null ? "-" : hunter.getTarget().getName()) + ", " + autoSkills(hunter) + ".");
							}
						}
						else if (World.getFirstVisibleObjectInRange(hunter, Item.class, 200, Item::isSpawned) != null)
						{
							standsLoot++;
						}
						else
						{
							standsOther++;
							LOGGER.info(TAG + "soak: " + hunter.getName() + " (" + hunter.getLevel() + " " + hunter.getPlayerClass() + ") stands, intention " + intention + ", target " + (hunter.getTarget() == null ? "-" : hunter.getTarget().getName()) + ", disabled " + hunter.isDisabled() + ", queued " + (hunter.getQueuedSkill() != null) + ".");
						}
					}
				}
			}
			if ((i % 10) == 9)
			{
				LOGGER.info(TAG + "soak after " + (i + 1) + " samples: hunters " + hunters + ", fights " + fights + ", on a mob busy with a stranger " + steals + ", beaten " + beaten + ", standing while beaten " + stands + " (servitor only " + standsServitor + ", caster between casts " + standsCaster + ", loot near " + standsLoot + ", other " + standsOther + "), beaten through the servitor only " + servitorOnly + "; idle mobs in sight " + idle + ", target itself " + idleSelf + ", stale target " + idleStale + ".");
			}
		}
	}
}
