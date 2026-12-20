/*
 * This file is part of the L2J Mobius project.
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU
 * General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program. If not, see <http://www.gnu.org/licenses/>.
 */
package custom.L2HubPvpEvents;

import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Collection;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Logger;

import org.l2jmobius.commons.threads.ThreadPool;
import org.l2jmobius.commons.time.SchedulingPattern;
import org.l2jmobius.commons.time.TimeUtil;
import org.l2jmobius.gameserver.config.RatesConfig;
import org.l2jmobius.gameserver.entity.World;
import org.l2jmobius.gameserver.entity.WorldObject;
import org.l2jmobius.gameserver.entity.actor.Npc;
import org.l2jmobius.gameserver.entity.actor.Player;
import org.l2jmobius.gameserver.entity.item.enums.ItemProcessType;
import org.l2jmobius.gameserver.managers.ScriptManager;
import org.l2jmobius.gameserver.managers.phantom.PhantomManager;
import org.l2jmobius.gameserver.managers.phantom.PhantomText;
import org.l2jmobius.gameserver.mechanics.script.Event;
import org.l2jmobius.gameserver.mechanics.script.Quest;

/**
 * L2Hub: PvP-ивенты Mobius (custom/events: TvT, Deathmatch, CtF) по расписанию из config/Custom/L2HubEvents.ini — для
 * охотников-фантомов, которых ядро фантомов записывает на открытую регистрацию; без них в одиночку ивент не набирает
 * участников и Mobius отменяет его сам.<br>
 * PvpEvents = False (по умолчанию) — расписания нет и порог уровня в скриптах прежний. Ключи TvT, Deathmatch, CtF — крон
 * «минуты часы день месяц день_недели» (SchedulingPattern Mobius), пусто — не запускать. PvpOnlyWithPlayers — старт только
 * при живом игроке в мире (с клиентом, не фантом и не офлайн-торговец). PvpMinLevel — порог уровня вместо зашитого в
 * скриптах (их константа MINIMUM_PARTICIPANT_LEVEL берёт его через minLevel). Пока идёт любой из трёх ивентов (в мире
 * стоит его менеджер или кто-то записан либо на арене), следующий не стартует: у Deathmatch на арене менеджера нет.
 * Перед ареной скрипты выкидывают вышедших из игры через offline: фантомы без клиента остаются в списке.
 * Размеры и бой TvT (TvTMinParticipants, TvTMaxParticipants, TvTReservedSlots, TvTFightMinutes) скрипт берёт через tvt, места — через full.
 * Скрипт хронико-независимый: Interlude, Gracia Epilogue, High Five.
 * @author L2Hub
 */
public class L2HubPvpEvents
{
	private static final Logger LOGGER = Logger.getLogger(L2HubPvpEvents.class.getName());
	private static final Path CONFIG = Paths.get("./config/Custom/L2HubEvents.ini");
	private static final String[] EVENTS =
	{
		"TvT",
		"Deathmatch",
		"CtF"
	};
	private static final Set<Integer> MANAGERS = Set.of(70010, 70011, 70012);
	private static final int LEVEL_GAP = tvt("PvpLevelGap", 0, 0, 200);
	private static final int REWARD_MOBS = tvt("PvpRewardMobs", 0, 0, 1000);
	private static final int REWARD_WINNER_FACTOR = tvt("PvpRewardWinnerFactor", 2, 1, 10);
	private static final boolean REWARD_SCROLLS = "true".equalsIgnoreCase(config().getProperty("PvpRewardScrolls", "False").trim());
	private static final int REWARD_MEDALS = tvt("PvpRewardMedals", 0, 0, 1000);
	/** Медаль за ивент: её меняют на странице ивентов Alt+B. */
	public static final int MEDAL_ITEM = tvt("PvpRewardMedalItem", 6393, 1, Integer.MAX_VALUE);
	private static final int REWARD_MINUTES = 20;
	// @formatter:off
	/** Средний моб High Five без рейтов, медианы датапака по десяткам уровней: уровень, опыт, SP, адена. */
	private static final int[][] MOBS =
	{
		{25, 1145, 56, 260},
		{35, 2329, 133, 489},
		{45, 4785, 329, 991},
		{55, 6413, 519, 1407},
		{65, 10379, 965, 2190},
		{75, 33396, 3622, 5910},
		{85, 82227, 8679, 9105}
	};
	/** Свитки по уровню: с какого уровня, на оружие, на броню. */
	private static final int[][] SCROLLS =
	{
		{76, 959, 960},
		{61, 729, 730},
		{52, 947, 948},
		{40, 951, 952},
		{20, 955, 956}
	};
	// @formatter:on
	/** Самопроверка L2HUBPACK: охотники, которые изображают живых игроков. */
	public static final Set<Player> TEST_LIVE = ConcurrentHashMap.newKeySet();

	private final boolean _onlyWithPlayers;

	private L2HubPvpEvents(Properties config)
	{
		_onlyWithPlayers = !"false".equalsIgnoreCase(config.getProperty("PvpOnlyWithPlayers", "True").trim());
		for (String name : EVENTS)
		{
			final String pattern = config.getProperty(name, "").trim();
			if (pattern.isEmpty())
			{
				continue;
			}
			try
			{
				schedule(name, new SchedulingPattern(pattern));
			}
			catch (Exception e)
			{
				LOGGER.warning("L2HubPvpEvents: " + name + " = " + pattern + " — не крон: " + e.getMessage());
			}
		}
	}

	private void schedule(String name, SchedulingPattern pattern)
	{
		final long delay = pattern.getDelayToNextFromNow();
		ThreadPool.schedule(() ->
		{
			fire(name);
			schedule(name, pattern);
		}, delay + 5000); // +5 с, как у Mobius: не попасть в ту же минуту повторно
		LOGGER.info("L2HubPvpEvents: " + name + " — следующий старт " + TimeUtil.getDateTimeString(System.currentTimeMillis() + delay));
	}

	private void fire(String name)
	{
		if (_onlyWithPlayers && !livePlayerOnline())
		{
			LOGGER.info("L2HubPvpEvents: " + name + " пропущен — в мире нет живого игрока.");
			return;
		}
		if (eventRunning())
		{
			LOGGER.info("L2HubPvpEvents: " + name + " пропущен — идёт PvP-ивент.");
			return;
		}
		final Quest script = ScriptManager.getInstance().getScript(name);
		if (!(script instanceof Event event))
		{
			LOGGER.warning("L2HubPvpEvents: нет ивента " + name + " среди скриптов.");
			return;
		}
		LOGGER.info("L2HubPvpEvents: " + (event.eventStart(null) ? "старт " + name + "." : name + " не стартовал — уже идёт."));
	}

	private static boolean livePlayerOnline()
	{
		for (Player player : World.getPlayers())
		{
			if ((player.getClient() != null) && !player.getClient().isDetached() && !player.isInOfflineMode())
			{
				return true;
			}
		}
		return false;
	}

	private static boolean eventRunning()
	{
		for (Player player : World.getPlayers())
		{
			if (player.isRegisteredOnEvent() || player.isOnEvent())
			{
				return true;
			}
		}
		for (WorldObject object : World.getVisibleObjects())
		{
			if ((object instanceof Npc npc) && MANAGERS.contains(npc.getId()))
			{
				return true;
			}
		}
		return false;
	}

	/**
	 * Участник вышел из игры — скрипт ивента убирает его перед ареной. У Mobius там isOnlineInt() != 1, а это и фантомы
	 * (персонажи без клиента): их выкидывало, ивент отменялся «мало участников», флаг записи у них оставался.
	 * @param player участник
	 * @return не в игре или офлайн-торговец
	 */
	public static boolean offline(Player player)
	{
		return (player == null) || !player.isOnline() || (player.isOnlineInt() == 2);
	}

	private static Properties config()
	{
		final Properties properties = new Properties();
		if (Files.isRegularFile(CONFIG))
		{
			try (Reader reader = Files.newBufferedReader(CONFIG, StandardCharsets.UTF_8))
			{
				properties.load(reader);
			}
			catch (Exception e)
			{
				LOGGER.warning("L2HubPvpEvents: " + CONFIG + ": " + e.getMessage());
			}
		}
		return properties;
	}

	private static boolean enabled(Properties config)
	{
		return "true".equalsIgnoreCase(config.getProperty("PvpEvents", "False").trim());
	}

	/**
	 * Порог уровня участника PvP-ивента: PvpMinLevel из L2HubEvents.ini, если PvpEvents = True, иначе прежний порог скрипта.
	 * @param original порог, зашитый в скрипте ивента
	 * @return порог уровня
	 */
	public static int minLevel(int original)
	{
		final Properties config = config();
		if (!enabled(config))
		{
			return original;
		}
		try
		{
			return Math.max(1, Integer.parseInt(config.getProperty("PvpMinLevel", String.valueOf(original)).trim()));
		}
		catch (NumberFormatException e)
		{
			return original;
		}
	}

	/**
	 * Размер или время TvT: ключ из L2HubEvents.ini, если PvpEvents = True, иначе значение из скрипта ивента.
	 * @param key ключ
	 * @param original значение, зашитое в скрипте
	 * @param min нижняя граница ключа
	 * @param max верхняя граница ключа
	 * @return значение; не число — значение из скрипта
	 */
	public static int tvt(String key, int original, int min, int max)
	{
		final Properties config = config();
		if (!enabled(config))
		{
			return original;
		}
		try
		{
			return Math.max(min, Math.min(max, Integer.parseInt(config.getProperty(key, String.valueOf(original)).trim())));
		}
		catch (NumberFormatException e)
		{
			return original;
		}
	}

	/**
	 * Мест на TvT нет: заняты все или для охотника — все, кроме reserved мест живым игрокам.
	 * @param registered записанные
	 * @param player кто записывается
	 * @param max всего мест
	 * @param reserved мест только для живых игроков
	 * @return записать нельзя
	 */
	public static boolean full(Set<Player> registered, Player player, int max, int reserved)
	{
		if (registered.size() >= max)
		{
			return true;
		}
		final PhantomManager phantoms = PhantomManager.getInstance();
		return (reserved > 0) && phantoms.isPhantom(player) && (registered.stream().filter(phantoms::isPhantom).count() >= (max - reserved));
	}

	public static long liveCount(Set<Player> registered)
	{
		return registered.stream().filter(L2HubPvpEvents::live).count();
	}

	private static boolean live(Player player)
	{
		return !PhantomManager.getInstance().isPhantom(player) || TEST_LIVE.contains(player);
	}

	/**
	 * Подбор по уровню (PvpLevelGap): живой игрок дерётся только с теми, кто не дальше PvpLevelGap от него. Живым важны другие живые: охотников не из своих пределов снимает {@link #admitted}.
	 * Охотнику важны живые, а пока их нет — другие охотники, чтобы и без живых 20-й уровень не вышел против 80-го.
	 * @param registered записанные
	 * @param player кто записывается
	 * @return записать нельзя, живому сказано почему
	 */
	public static boolean levelRefused(Set<Player> registered, Player player)
	{
		return levelRefused(registered, player, LEVEL_GAP);
	}

	public static boolean levelRefused(Set<Player> registered, Player player, int gap)
	{
		if (gap <= 0)
		{
			return false;
		}
		final boolean phantomOnly = !live(player) && registered.stream().noneMatch(L2HubPvpEvents::live);
		for (Player other : registered)
		{
			if ((phantomOnly || live(other)) && (Math.abs(other.getLevel() - player.getLevel()) > gap))
			{
				if (!PhantomManager.getInstance().isPhantom(player))
				{
					player.sendMessage(PhantomText.tr("Сейчас на этот ивент набор для уровней ") + bandLow(registered, 1, gap) + "–" + bandHigh(registered, 200, gap) + PhantomText.tr(", у тебя ") + player.getLevel() + PhantomText.tr(". Жди следующего."));
				}
				return true;
			}
		}
		return false;
	}

	/**
	 * Живой записался: охотники не из его пределов снимаются с записи, на их места придут подходящие.
	 * @param script ивент
	 * @param registered записанные
	 * @param player кто записался
	 */
	public static void admitted(Quest script, Set<Player> registered, Player player)
	{
		admitted(script, registered, player, LEVEL_GAP);
	}

	public static void admitted(Quest script, Set<Player> registered, Player player, int gap)
	{
		if ((gap <= 0) || !live(player))
		{
			return;
		}
		for (Player other : registered)
		{
			if (!live(other) && (Math.abs(other.getLevel() - player.getLevel()) > gap))
			{
				script.onEvent("CancelParticipation", null, other);
			}
		}
	}

	/**
	 * @param registered записанные
	 * @param floor порог уровня ивента
	 * @return с какого уровня сейчас пустят живого, для доски Alt+B
	 */
	public static int bandLow(Set<Player> registered, int floor)
	{
		return bandLow(registered, floor, LEVEL_GAP);
	}

	public static int bandLow(Set<Player> registered, int floor, int gap)
	{
		int low = floor;
		for (Player other : registered)
		{
			if ((gap > 0) && live(other))
			{
				low = Math.max(low, other.getLevel() - gap);
			}
		}
		return low;
	}

	/**
	 * @param registered записанные
	 * @param ceiling предел уровня ивента
	 * @return до какого уровня сейчас пустят живого, для доски Alt+B
	 */
	public static int bandHigh(Set<Player> registered, int ceiling)
	{
		return bandHigh(registered, ceiling, LEVEL_GAP);
	}

	public static int bandHigh(Set<Player> registered, int ceiling, int gap)
	{
		int high = ceiling;
		for (Player other : registered)
		{
			if ((gap > 0) && live(other))
			{
				high = Math.min(high, other.getLevel() + gap);
			}
		}
		return high;
	}

	/** Средний моб на уровне: столбец из {@link #MOBS} между соседними десятками. */
	private static double mob(int level, int column)
	{
		if (level <= MOBS[0][0])
		{
			return MOBS[0][column];
		}
		for (int i = 1; i < MOBS.length; i++)
		{
			if (level <= MOBS[i][0])
			{
				final double part = (double) (level - MOBS[i - 1][0]) / (MOBS[i][0] - MOBS[i - 1][0]);
				return MOBS[i - 1][column] + ((MOBS[i][column] - MOBS[i - 1][column]) * part);
			}
		}
		return MOBS[MOBS.length - 1][column];
	}

	private record Rewards(int mobs, int factor, int medals, boolean scrolls)
	{
		double units(int minutes, boolean winner)
		{
			return ((double) mobs * minutes * (winner ? factor : 1)) / REWARD_MINUTES;
		}

		int medalCount(int minutes, boolean winner)
		{
			return medals <= 0 ? 0 : Math.max(1, (int) Math.round(((double) medals * minutes * (winner ? factor : 1)) / REWARD_MINUTES));
		}
	}

	private static final Rewards COMMON = new Rewards(REWARD_MOBS, REWARD_WINNER_FACTOR, REWARD_MEDALS, REWARD_SCROLLS);
	private static final Rewards TEAM = new Rewards(tvt("TvTRewardMobs", REWARD_MOBS, 0, 1000), tvt("TvTRewardWinnerFactor", REWARD_WINNER_FACTOR, 1, 10),
		tvt("TvTRewardMedals", REWARD_MEDALS, 0, 1000), teamScrolls());

	private static boolean teamScrolls()
	{
		final Properties props = config();
		final String value = props.getProperty("TvTRewardScrolls", "").trim();
		// Опечатка в значении — как пустой ключ: общие правила, а не молчаливое «выключено».
		return enabled(props) && (value.equalsIgnoreCase("true") || value.equalsIgnoreCase("false")) ? Boolean.parseBoolean(value) : REWARD_SCROLLS;
	}

	/**
	 * @param level уровень
	 * @param minutes сколько минут идёт бой этого ивента
	 * @param winner победитель
	 * @return адена за ивент
	 */
	public static long rewardAdena(int level, int minutes, boolean winner)
	{
		return rewardAdena(level, COMMON.units(minutes, winner));
	}

	private static long rewardAdena(int level, double units)
	{
		final Float rate = RatesConfig.RATE_DROP_AMOUNT_BY_ID == null ? null : RatesConfig.RATE_DROP_AMOUNT_BY_ID.get(57);
		return (long) (units * mob(level, 3) * (rate != null ? rate : RatesConfig.RATE_DEATH_DROP_AMOUNT_MULTIPLIER));
	}

	/**
	 * @param level уровень
	 * @param minutes сколько минут идёт бой этого ивента
	 * @param winner победитель
	 * @return опыт за ивент живому игроку
	 */
	public static long rewardExp(int level, int minutes, boolean winner)
	{
		return rewardExp(level, COMMON.units(minutes, winner));
	}

	private static long rewardExp(int level, double units)
	{
		return (long) (units * mob(level, 1) * RatesConfig.RATE_XP);
	}

	/**
	 * Свиток по уровню.
	 * @param level уровень
	 * @param weapon на оружие, иначе на броню
	 * @return предмет или 0, если ниже D
	 */
	public static int rewardScroll(int level, boolean weapon)
	{
		for (int[] row : SCROLLS)
		{
			if (level >= row[0])
			{
				return row[weapon ? 1 : 2];
			}
		}
		return 0;
	}

	/**
	 * @param minutes сколько минут идёт бой этого ивента
	 * @param winner победитель
	 * @return медали живому игроку за ивент, 0 — медали выключены
	 */
	public static int rewardMedals(int minutes, boolean winner)
	{
		return COMMON.medalCount(minutes, winner);
	}

	/**
	 * Для страницы ивентов доски: медали за бой TvT, а если у TvT они выключены — по общим правилам (Deathmatch, CtF).
	 * @param minutes сколько минут идёт бой
	 * @param winner победитель
	 * @return медали живому игроку, 0 — медали выключены везде
	 */
	public static int boardMedals(int minutes, boolean winner)
	{
		final int team = TEAM.medalCount(minutes, winner);
		return team > 0 ? team : COMMON.medalCount(minutes, winner);
	}

	/**
	 * @return кто победил в командном ивенте; ничья — никто
	 */
	public static Collection<Player> teamWinners(Set<Player> blue, Set<Player> red, boolean forfeit, int blueScore, int redScore)
	{
		if (forfeit)
		{
			return blue.isEmpty() && !red.isEmpty() ? red : blue;
		}
		return blueScore > redScore ? blue : redScore > blueScore ? red : Set.of();
	}

	/**
	 * Конец ивента: награда всем, кто дошёл до конца боя, сверх того, что скрипт даёт победителю. Охотникам только адена: уровнем они идут своим ходом.
	 * @param participants участники
	 * @param winners победители
	 * @param scores счёт
	 * @param minutes сколько минут идёт бой этого ивента
	 * @param instanceId инстанс арены
	 */
	public static void finish(Set<Player> participants, Collection<Player> winners, Map<Player, Integer> scores, int minutes, int instanceId)
	{
		finish(participants, winners, scores, minutes, instanceId, false);
	}

	/** Дополнительная награда для сверки L2HubPackTest. Приз скрипта за победу считается отдельно. */
	public record RewardCheck(long adena, long exp, int medals, boolean scrolls)
	{
	}

	public static RewardCheck rewardCheck(boolean tvt, int level, int minutes, boolean winner)
	{
		final Rewards rules = tvt ? TEAM : COMMON;
		if (rules.mobs() <= 0)
		{
			return new RewardCheck(0, 0, 0, false);
		}
		final double units = rules.units(minutes, winner);
		return new RewardCheck(rewardAdena(level, units), rewardExp(level, units), rules.medalCount(minutes, winner), rules.scrolls());
	}

	public static void finish(Set<Player> participants, Collection<Player> winners, Map<Player, Integer> scores, int minutes, int instanceId, boolean team)
	{
		final Rewards rewards = team ? TEAM : COMMON;
		if (rewards.mobs() <= 0)
		{
			return;
		}
		final int top = scores.values().stream().mapToInt(Integer::intValue).max().orElse(0);
		for (Player player : participants)
		{
			if ((player == null) || (player.getInstanceId() != instanceId))
			{
				continue;
			}
			final boolean winner = winners.contains(player);
			final int level = player.getLevel();
			final double units = rewards.units(minutes, winner);
			final long adena = rewardAdena(level, units);
			player.addAdena(ItemProcessType.REWARD, adena, player, true);
			if (!live(player))
			{
				continue;
			}
			final long exp = rewardExp(level, units);
			player.addExpAndSp(exp, units * mob(level, 2) * RatesConfig.RATE_SP);
			player.sendMessage(PhantomText.tr("Награда за ивент: ") + adena + PhantomText.tr(" адены и ") + exp + PhantomText.tr(" опыта."));
			if (rewards.scrolls())
			{
				final int armor = winner ? rewardScroll(level, false) : 0;
				if (armor > 0)
				{
					player.addItem(ItemProcessType.REWARD, armor, 1, player, true);
				}
				final int weapon = (top > 0) && (scores.getOrDefault(player, 0) == top) ? rewardScroll(level, true) : 0;
				if (weapon > 0)
				{
					player.addItem(ItemProcessType.REWARD, weapon, 1, player, true);
				}
			}
			final int medals = rewards.medalCount(minutes, winner);
			// L2Hub x10: награда за бой — сразу коины в кошелёк, без медалей (у x10 две валюты: коины и жетоны стиля).
			if ((medals > 0) && org.l2jmobius.gameserver.managers.world.X10World.enabled())
			{
				org.l2jmobius.gameserver.managers.world.X10World.pvpReward(player, medals);
			}
			else if (medals > 0)
			{
				player.addItem(ItemProcessType.REWARD, MEDAL_ITEM, medals, player, true);
			}
			LOGGER.info("L2HubPvpEvents: " + player.getName() + " (" + level + ") gets " + adena + " adena, " + exp + " exp and " + medals + " medals" + (winner ? ", winner" : "") + ".");
		}
	}

	public static void main(String[] args)
	{
		final Properties config = config();
		if (enabled(config))
		{
			new L2HubPvpEvents(config);
		}
		else
		{
			LOGGER.info("L2HubPvpEvents: PvP-ивенты по расписанию выключены (PvpEvents = False в L2HubEvents.ini).");
		}
	}
}
