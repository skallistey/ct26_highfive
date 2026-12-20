package custom.L2HubBoardTest;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.l2jmobius.commons.threads.ThreadPool;
import org.l2jmobius.gameserver.cache.HtmCache;
import org.l2jmobius.gameserver.config.custom.AutoPlayConfig;
import org.l2jmobius.gameserver.config.custom.PhantomHuntersConfig;
import org.l2jmobius.gameserver.data.SpawnTable;
import org.l2jmobius.gameserver.data.sql.ClanTable;
import org.l2jmobius.gameserver.data.xml.InitialShortcutData;
import org.l2jmobius.gameserver.data.xml.ItemData;
import org.l2jmobius.gameserver.data.xml.MultisellData;
import org.l2jmobius.gameserver.entity.Location;
import org.l2jmobius.gameserver.entity.World;
import org.l2jmobius.gameserver.entity.actor.Creature;
import org.l2jmobius.gameserver.entity.actor.Player;
import org.l2jmobius.gameserver.entity.actor.enums.npc.RaidBossStatus;
import org.l2jmobius.gameserver.entity.actor.enums.player.MacroType;
import org.l2jmobius.gameserver.entity.actor.enums.player.PrivateStoreType;
import org.l2jmobius.gameserver.entity.actor.enums.player.ShortcutType;
import org.l2jmobius.gameserver.entity.actor.holders.player.Macro;
import org.l2jmobius.gameserver.entity.actor.holders.player.MacroCmd;
import org.l2jmobius.gameserver.entity.actor.holders.player.Shortcut;
import org.l2jmobius.gameserver.entity.actor.instance.RaidBoss;
import org.l2jmobius.gameserver.entity.item.EtcItem;
import org.l2jmobius.gameserver.entity.item.enums.ItemProcessType;
import org.l2jmobius.gameserver.entity.item.instance.Item;
import org.l2jmobius.gameserver.entity.itemcontainer.Inventory;
import org.l2jmobius.gameserver.entity.itemcontainer.PlayerInventory;
import org.l2jmobius.gameserver.entity.spawns.Spawn;
import org.l2jmobius.gameserver.handler.CommunityBoardHandler;
import org.l2jmobius.gameserver.handler.IItemHandler;
import org.l2jmobius.gameserver.handler.ItemHandler;
import org.l2jmobius.gameserver.mechanics.events.Containers;
import org.l2jmobius.gameserver.mechanics.events.EventType;
import org.l2jmobius.gameserver.managers.RaidBossSpawnManager;
import org.l2jmobius.gameserver.managers.phantom.HuntSpotData;
import org.l2jmobius.gameserver.managers.phantom.PhantomHunterManager;
import org.l2jmobius.gameserver.managers.phantom.PhantomManager;
import org.l2jmobius.gameserver.managers.phantom.PhantomStores;
import org.l2jmobius.gameserver.entity.clan.Clan;
import org.l2jmobius.gameserver.taskmanagers.AutoPlayTaskManager;

import handlers.bypass.communityboard.L2HubBoard;
import handlers.bypass.communityboard.L2HubFind;
import handlers.bypass.communityboard.L2HubKarma;
import handlers.bypass.communityboard.L2HubKits;
import handlers.bypass.communityboard.L2HubRaids;
import handlers.chat.commands.voiced.AutoPlay;

/**
 * L2Hub: самопроверка доски Alt+B на High Five, только на копии базы: {@code HuntersSelfTest = L2HUBBOARD} в PhantomHunters.ini.<br>
 * Охотник играет игрока: страницы и телепорт спотов, создание клана и прокачка его предметами Clan Items, стартовые наборы по классам. Страницы — в log/, итог — строки в логе.
 * @author L2Hub
 */
public class L2HubBoardTest
{
	private static final Logger LOGGER = Logger.getLogger(L2HubBoardTest.class.getName());
	private static final String TAG = "L2HubBoardTest: SelfTest L2HUBBOARD: ";
	private static final Location GIRAN = new Location(83400, 147943, -3404);
	private static final int PAGE_LIMIT = 16250;
	private static final int CLAN_LIST = 50040008;
	private static final int[] BANDS =
	{
		1,
		10,
		20,
		30,
		40,
		50,
		60,
		70,
		80
	};
	private static final Pattern GO = Pattern.compile("_bbshubspots go (\\d+) ");
	private static final long STARTED = System.currentTimeMillis();
	private static int _ok;
	private static int _wrong;

	public static void main(String[] args)
	{
		if ("L2HUBBOARD".equalsIgnoreCase(PhantomHuntersConfig.HUNTERS_SELF_TEST))
		{
			ThreadPool.schedule(L2HubBoardTest::start, 60000);
		}
	}

	private static void start()
	{
		if ((free().size() < 100) && ((System.currentTimeMillis() - STARTED) < (7 * 60000L)))
		{
			ThreadPool.schedule(L2HubBoardTest::start, 15000);
			return;
		}
		try
		{
			final List<Player> spare = free();
			LOGGER.info(TAG + "free hunters " + spare.size() + ".");
			spots(pick(spare, p -> p.getLevel() >= 20));
			clan(pick(spare, p -> (p.getClan() == null) && (p.getLevel() >= 10)), spare);
			kits(spare);
			boxes(spare);
			macros(spare);
			firstStart(spare);
			search(spare);
			LOGGER.info(TAG + "done: " + _ok + " ok, " + _wrong + " wrong.");
		}
		catch (Throwable e)
		{
			LOGGER.log(Level.WARNING, TAG + "failed: " + e, e);
		}
	}

	/**
	 * Поиск вещи, статус рейд-боссов и снятие кармы: страницы, кнопки и деньги.
	 */
	private static void search(List<Player> spare) throws Exception
	{
		check("handlers of search, raids, karma", (CommunityBoardHandler.getInstance().getHandler(L2HubFind.COMMAND) != null) && (CommunityBoardHandler.getInstance().getHandler(L2HubRaids.COMMAND) != null) && (CommunityBoardHandler.getInstance().getHandler(L2HubKarma.COMMAND) != null));
		final Player player = pick(spare, p -> p.getLevel() >= 20);
		if (player == null)
		{
			check("search: no hunter to play", false);
			return;
		}
		park(player);

		// GM-шоп.
		final String soulshots = find(player, "shop", "1", "soulshot");
		Files.writeString(Path.of("./log/L2HubBoardFind.html"), soulshots);
		check("find: soulshots in the shop, " + soulshots.length() + " chars", soulshots.contains(L2HubFind.COMMAND + " open 50039938 ") && (soulshots.length() < PAGE_LIMIT));
		check("find: by number", find(player, "shop", "1", "1463").contains("&#1463;"));
		check("find: hidden lists stay hidden", !find(player, "shop", "1", "Infinity", "Blade").contains(" open 50039980 ") && !find(player, "shop", "1", "Infinity", "Blade").contains("&#6611;"));
		check("find: one letter asks for more", !find(player, "shop", "1", "a").contains(" open "));
		final String dirty = find(player, "shop", "1", "<img", "src=\"x\">%y$z");
		check("find: query is cleaned", !dirty.contains("<img src=\"x") && !dirty.contains("%y") && !dirty.contains("$z"));
		final String paged = find(player, "shop", "2", "soulshot");
		check("find: second page", paged.contains(L2HubFind.COMMAND + " shop 1 soulshot") && paged.contains(" 2 soulshot"));
		L2HubFind.content(player, new String[]
		{
			L2HubFind.COMMAND,
			"open",
			"50039938",
			"1",
			"soulshot"
		});
		check("find: open sends the list", (player.getMultiSell() != null) && (player.getMultiSell().getListId() == 50039938));
		check("find: where to buy", L2HubFind.whereToBuy(player, 1463).contains(L2HubFind.COMMAND + " open 50039938 ") && L2HubFind.whereToBuy(player, 1463).contains(L2HubFind.COMMAND + " store 1 "));

		// Поиск дропа: вещи только из шопа не падают на пустом списке мобов.
		final List<Integer> shopOnly = new ArrayList<>();
		for (int itemId = 1; (itemId < 25000) && (shopOnly.size() < 60); itemId++)
		{
			if (L2HubFind.inShop(player, itemId))
			{
				shopOnly.add(itemId);
			}
		}
		for (int itemId : shopOnly)
		{
			CommunityBoardHandler.getInstance().handleParseCommand("_bbs_search_drop " + itemId + " 1 x y", player);
		}
		CommunityBoardHandler.getInstance().handleParseCommand("_bbs_search_item soulshot", player);
		check("drop search: shop items open without mobs, " + shopOnly.size(), shopOnly.size() == 60);

		// Лавки: живой продавец и скрытый.
		Player seller = null;
		for (Player other : World.getPlayers())
		{
			if ((other != player) && (other.getPrivateStoreType() == PrivateStoreType.SELL) && !other.getSellList().getItems().isEmpty() && !PhantomManager.getInstance().isSecret(other))
			{
				seller = other;
				break;
			}
		}
		if (seller == null)
		{
			LOGGER.info(TAG + "find: no store of a player or hunter now.");
		}
		else
		{
			final String wanted = seller.getSellList().getItems().iterator().next().getItem().getName().replaceAll("[^A-Za-z0-9 ]", " ").replaceAll(" +", " ").strip();
			final String store = find(player, "store", "1", wanted);
			Files.writeString(Path.of("./log/L2HubBoardStores.html"), store);
			check("find: store of " + seller.getName() + " by '" + wanted + "'", store.contains(seller.getName() + "</td>") || store.contains(" 1 " + wanted));
			final Field quiet = PhantomManager.class.getDeclaredField("_quiet");
			quiet.setAccessible(true);
			@SuppressWarnings("unchecked")
			final Set<String> hidden = (Set<String>) quiet.get(PhantomManager.getInstance());
			final boolean added = hidden.add(seller.getName().toLowerCase());
			final String without = find(player, "store", "1", wanted);
			if (added)
			{
				hidden.remove(seller.getName().toLowerCase());
			}
			check("find: a hidden seller is not listed", !without.contains(seller.getName() + "</td>"));
		}
		final List<PhantomStores.Offer> offers = PhantomStores.offers();
		LOGGER.info(TAG + "find: town store goods " + offers.size() + ".");
		for (PhantomStores.Offer offer : offers)
		{
			final Spawn spawn = SpawnTable.getInstance().getAnySpawn(offer.npcId());
			if ((spawn != null) && (spawn.getLastSpawn() != null))
			{
				final String name = ItemData.getInstance().getTemplate(offer.itemId()).getName().replaceAll("[^A-Za-z0-9 ]", " ").replaceAll(" +", " ").strip();
				final String town = find(player, "store", "1", name);
				check("find: town store of " + offer.seller() + " by '" + name + "'", town.contains(L2HubFind.COMMAND + " mark ") || town.contains(L2HubFind.COMMAND + " go "));
				break;
			}
		}

		// Рейд-боссы.
		final int[] before = L2HubRaids.counts();
		final String raids = L2HubRaids.content(player, new String[]
		{
			L2HubRaids.COMMAND
		});
		Files.writeString(Path.of("./log/L2HubBoardRaids.html"), raids);
		check("raids: " + before[0] + " alive, " + before[1] + " dead, " + before[2] + " not up, page " + raids.length() + " chars", ((before[0] + before[1]) > 50) && (raids.length() < PAGE_LIMIT) && raids.contains(L2HubRaids.COMMAND + " map "));
		// Клиент не расшифровывает сущности в value кнопки: «&lt;&lt;» на кнопке так и было написано.
		check("raids: back to the world, page buttons in words", raids.contains("bypass _bbshubworld\"") && raids.contains("bypass " + L2HubRaids.COMMAND + " 0 2\"") && !raids.contains("value=\"&"));
		for (int band : new int[]
		{
			20,
			30,
			40,
			50,
			60,
			70,
			80
		})
		{
			final String page = L2HubRaids.content(player, new String[]
			{
				L2HubRaids.COMMAND,
				String.valueOf(band)
			});
			if ((page.length() >= PAGE_LIMIT) || !page.contains(L2HubRaids.COMMAND + " map "))
			{
				check("raids: band " + band + ", " + page.length() + " chars", false);
			}
		}
		check("raids: map of an unknown boss does not break the page", L2HubRaids.content(player, new String[]
		{
			L2HubRaids.COMMAND,
			"map",
			"1",
			"0",
			"1"
		}).contains(L2HubRaids.COMMAND));
		RaidBoss victim = null;
		for (RaidBoss boss : RaidBossSpawnManager.getInstance().getBosses().values())
		{
			if (boss.getRaidStatus() == RaidBossStatus.ALIVE)
			{
				victim = boss;
				break;
			}
		}
		if (victim != null)
		{
			victim.doDie(null);
			final int[] after = L2HubRaids.counts();
			check("raids: killed " + victim.getName() + " shows dead", (RaidBossSpawnManager.getInstance().getRaidBossStatusId(victim.getId()) == RaidBossStatus.DEAD) && (after[1] > before[1]));
		}

		// Карма.
		final long price = L2HubKarma.price();
		player.addAdena(ItemProcessType.FEE, 1000000 * price, player, false);
		player.setKarma(500);
		final long adena = player.getAdena();
		final String form = L2HubKarma.content(player, new String[]
		{
			L2HubKarma.COMMAND
		});
		check("karma: page offers the payment", form.contains(L2HubKarma.COMMAND + " pay all") && form.contains(L2HubKarma.COMMAND + " pay $points"));
		L2HubKarma.content(player, new String[]
		{
			L2HubKarma.COMMAND,
			"pay",
			"100"
		});
		check("karma: part of it", (player.getKarma() == 400) && (player.getAdena() == (adena - (100 * price))));
		L2HubKarma.content(player, new String[]
		{
			L2HubKarma.COMMAND,
			"pay",
			"junk"
		});
		check("karma: junk changes nothing", (player.getKarma() == 400) && (player.getAdena() == (adena - (100 * price))));
		L2HubKarma.content(player, new String[]
		{
			L2HubKarma.COMMAND,
			"pay",
			"999999"
		});
		check("karma: never above what is there", (player.getKarma() == 0) && (player.getAdena() == (adena - (500 * price))));
		player.setKarma(500);
		player.setPvpFlag(1);
		L2HubKarma.content(player, new String[]
		{
			L2HubKarma.COMMAND,
			"pay",
			"all"
		});
		check("karma: not while flagged", player.getKarma() == 500);
		player.setPvpFlag(0);
		player.reduceAdena(ItemProcessType.FEE, player.getAdena(), player, false);
		L2HubKarma.content(player, new String[]
		{
			L2HubKarma.COMMAND,
			"pay",
			"all"
		});
		check("karma: not without adena", player.getKarma() == 500);
		check("karma: world offers it", L2HubBoard.world(player).contains("bypass " + L2HubKarma.COMMAND + "\""));
		final Method canUse = L2HubBoard.class.getDeclaredMethod("canUse", Player.class);
		canUse.setAccessible(true);
		check("karma: the board still refuses the rest", !((Boolean) canUse.invoke(null, player)));
		CommunityBoardHandler.getInstance().handleParseCommand("_bbshome", player);
		player.setKarma(0);
		check("karma: world without karma has no such row", !L2HubBoard.world(player).contains("bypass " + L2HubKarma.COMMAND + "\""));
	}

	private static String find(Player player, String... words)
	{
		final String[] args = new String[words.length + 1];
		args[0] = L2HubFind.COMMAND;
		System.arraycopy(words, 0, args, 1, words.length);
		return L2HubFind.content(player, args);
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
	 * Снять с охотников (иначе уйдёт качаться) и поставить в мирном Гиране.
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
			player.standUp(); // сидячему SitDownTask ставит паралич до вставания
			Thread.sleep(3000);
		}
		player.teleToLocation(GIRAN);
		for (int i = 0; (i < 40) && player.isInCombat(); i++)
		{
			Thread.sleep(500);
		}
		Thread.sleep(500);
	}

	private static void spots(Player player) throws Exception
	{
		if (player == null)
		{
			check("spots: no hunter to play", false);
			return;
		}
		park(player);
		final String bands = L2HubBoard.spots(player, new String[]
		{
			"_bbshubspots"
		});
		Files.writeString(Path.of("./log/L2HubBoardSpots.html"), bands);
		check("spots: bands page " + bands.length() + " chars", (bands.length() < PAGE_LIMIT) && bands.contains("_bbshubspots 20") && bands.contains("80+"));
		check("teleport: towns and bands on one page", bands.contains("_bbsteleport;Giran") && !bands.contains("%spot_bands%") && !bands.contains("%navigation%"));
		sections(player);

		int rows = 0;
		int longest = 0;
		int maxRows = 0;
		int pagesTotal = 0;
		String sample = null;
		final Map<String, Integer> names = new HashMap<>();
		for (int band : BANDS)
		{
			for (int page = 0;; page++)
			{
				final String html = L2HubBoard.spots(player, new String[]
				{
					"_bbshubspots",
					String.valueOf(band),
					String.valueOf(page)
				});
				longest = Math.max(longest, html.length());
				pagesTotal++;
				final Matcher m = GO.matcher(html);
				int onPage = 0;
				while (m.find())
				{
					onPage++;
					names.merge(m.group(1), 1, Integer::sum);
				}
				rows += onPage;
				maxRows = Math.max(maxRows, onPage);
				if ((band == 20) && (page == 0))
				{
					sample = html;
				}
				if (!html.contains("_bbshubspots " + band + " " + (page + 1)))
				{
					break;
				}
			}
		}
		Files.writeString(Path.of("./log/L2HubBoardSpotsList.html"), sample);
		final int all = HuntSpotData.getInstance().getSpots().size();
		check("spots: " + pagesTotal + " pages, " + rows + " rows of " + all + " spots, longest page " + longest + " chars, at most " + maxRows + " rows", (longest < PAGE_LIMIT) && (maxRows <= 10) && (rows > 0) && (rows <= all));
		check("spots: every row once, across pages", names.values().stream().allMatch(c -> c == 1));

		final Matcher first = GO.matcher(sample);
		first.find();
		final int index = Integer.parseInt(first.group(1));
		final Location entry = HuntSpotData.getInstance().getSpots().get(index).entry;
		final String[] go =
		{
			"_bbshubspots",
			"go",
			String.valueOf(index),
			"20",
			"0"
		};

		player.setKarma(100);
		final String refused = L2HubBoard.spots(player, go);
		check("spots: karma keeps you here", (refused != null) && (player.calculateDistance3D(GIRAN) < 500));
		player.setKarma(0);

		final String past = L2HubBoard.spots(player, new String[]
		{
			"_bbshubspots",
			"go",
			"999999",
			"20",
			"0"
		});
		check("spots: bad number keeps you here", (past != null) && (player.calculateDistance3D(GIRAN) < 500));

		final long adena = player.getAdena();
		final String flew = L2HubBoard.spots(player, go);
		check("spots: teleport at " + player.getX() + "," + player.getY() + " to " + entry.getX() + "," + entry.getY(), (flew == null) && (player.calculateDistance2D(entry) < 300));
		check("spots: fee as the board, adena " + adena + " -> " + player.getAdena(), player.getAdena() == adena);
		final Field disabled = Creature.class.getDeclaredField("_allSkillsDisabled");
		disabled.setAccessible(true);
		check("spots: skills blocked for the flight", disabled.getBoolean(player));
		Thread.sleep(3500);
		check("spots: skills back after the flight, stunned " + player.isStunned() + ", sleeping " + player.isSleeping() + ", paralyzed " + player.isParalyzed() + ", sitting " + player.isSitting(), !disabled.getBoolean(player));
		player.teleToLocation(GIRAN);
	}

	/**
	 * Разделы доски: в навигации только они, остальное — на их страницах.
	 */
	private static void sections(Player player)
	{
		final String navigation = HtmCache.getInstance().getHtm(player, "data/html/CommunityBoard/Custom/navigation.html");
		check("navigation: " + (navigation.split("<button").length - 1) + " buttons", ((navigation.split("<button").length - 1) == 11) && navigation.contains("bypass _bbshubhelp\"") && navigation.contains("bypass _bbshubplay\"") && navigation.contains("bypass _bbshubspots\"") && navigation.contains("bypass _bbshubworld\"") && navigation.contains("bypass _bbshubclan\"") && !navigation.contains("_bbshubwars") && !navigation.contains("gatekeeper/main.html") && !navigation.contains("voice ."));
		final String world = L2HubBoard.world(player);
		check("world: hunters, daily, raid, world now", world.contains("bypass _bbshubhunters\"") && world.contains("bypass voice .daily\"") && world.contains("bypass voice .raid\"") && world.contains("bypass voice .world\"") && (world.length() < PAGE_LIMIT));
		final String recruit = L2HubBoard.clanTabs("_bbshubclan");
		final String wars = L2HubBoard.clanTabs("_bbshubwars");
		check("clan tabs: the other tab is a button", recruit.contains("bypass _bbshubwars\"") && !recruit.contains("bypass _bbshubclan\"") && wars.contains("bypass _bbshubclan\"") && !wars.contains("bypass _bbshubwars\""));
		check("handler of the world section", CommunityBoardHandler.getInstance().getHandler("_bbshubworld") != null);
		final boolean autoPlayOn = org.l2jmobius.gameserver.handler.VoicedCommandHandler.getInstance().getHandler("play") != null;
		final String play = L2HubBoard.play(player);
		check("auto-play button: enabled " + autoPlayOn + ", window or explanation", autoPlayOn ? (play == null) : ((play != null) && play.contains("EnableAutoPlay") && (play.length() < PAGE_LIMIT)));
		check("handler of the auto-play button", CommunityBoardHandler.getInstance().getHandler("_bbshubplay") != null);
		final boolean wasRegistered = player.isRegisteredOnEvent();
		final boolean wasOnEvent = player.isOnEvent();
		player.setOnEvent(false);
		player.setRegisteredOnEvent(false);
		final String freeNote = L2HubBoard.eventLogoutNote(player);
		player.setRegisteredOnEvent(true);
		final String signedNote = L2HubBoard.eventLogoutNote(player);
		final boolean signedCanLeave = player.canLogout();
		player.setRegisteredOnEvent(false);
		player.setOnEvent(true);
		final String arenaNote = L2HubBoard.eventLogoutNote(player);
		final boolean arenaCanLeave = player.canLogout();
		player.setOnEvent(wasOnEvent);
		player.setRegisteredOnEvent(wasRegistered);
		check("events: logout note matches the ban, signed can leave " + signedCanLeave + ", arena can leave " + arenaCanLeave, !signedCanLeave && !arenaCanLeave && !freeNote.contains("LEVEL") && signedNote.contains("LEVEL") && arenaNote.contains("LEVEL") && !signedNote.equals(arenaNote));
	}

	private static void clan(Player player, List<Player> spare) throws Exception
	{
		if (player == null)
		{
			check("clan: no clanless hunter to play", false);
			return;
		}
		park(player);
		final String form = L2HubBoard.clan(player, new String[]
		{
			"_bbshubclan"
		});
		Files.writeString(Path.of("./log/L2HubBoardClanForm.html"), form);
		check("clan: form for the clanless", form.contains("create $clan_name"));

		for (String[] bad : new String[][]
		{
			{ "_bbshubclan", "create" },
			{ "_bbshubclan", "create", "two", "words" },
			{ "_bbshubclan", "create", "bad!name" },
			{ "_bbshubclan", "create", "x" },
			{ "_bbshubclan", "create", "abcdefghijklmnopq" }
		})
		{
			L2HubBoard.clan(player, bad);
			check("clan: refused " + String.join(" ", bad), player.getClan() == null);
		}

		final Player young = pick(spare, p -> (p.getClan() == null) && (p.getLevel() < 10));
		if (young != null)
		{
			park(young);
			L2HubBoard.clan(young, new String[]
			{
				"_bbshubclan",
				"create",
				"L2HubBoardYoung"
			});
			check("clan: level " + young.getLevel() + " refused", young.getClan() == null);
		}

		final String name = "L2HubBoard" + (System.currentTimeMillis() % 100000);
		final String page = L2HubBoard.clan(player, new String[]
		{
			"_bbshubclan",
			"create",
			name
		});
		final Clan clan = player.getClan();
		check("clan: created " + name + ", leader", (clan != null) && clan.getName().equals(name) && player.isClanLeader());
		check("clan: form is gone", !page.contains("create $clan_name"));
		if (clan == null)
		{
			return;
		}
		L2HubBoard.clan(player, new String[]
		{
			"_bbshubclan",
			"create",
			name + "2"
		});
		check("clan: second clan refused", (player.getClan() == clan) && (ClanTable.getInstance().getClanByName(name + "2") == null));

		final Field entries = MultisellData.class.getDeclaredField("_entries");
		entries.setAccessible(true);
		check("clan items: list " + CLAN_LIST + " is loaded", ((Map<?, ?>) entries.get(MultisellData.getInstance())).containsKey(CLAN_LIST));
		player.setSp(100000000L);
		clan.changeLevel(2);
		for (int[] step : new int[][]
		{
			{ 3, 1419 },
			{ 4, 3874 },
			{ 5, 3870 }
		})
		{
			final boolean empty = !clan.levelUpClan(player);
			player.addItem(ItemProcessType.QUEST, step[1], 1, player, false);
			final boolean up = clan.levelUpClan(player);
			check("clan items: level " + step[0] + " needs " + ItemData.getInstance().getTemplate(step[1]).getName(), empty && up && (clan.getLevel() == step[0]) && (player.getInventory().getInventoryItemCount(step[1], -1) == 0));
		}
		ClanTable.getInstance().destroyClan(clan.getId());
		check("clan: test clan dissolved", ClanTable.getInstance().getClanByName(name) == null);
	}

	private static void kits(List<Player> spare) throws Exception
	{
		check("handlers of the new commands", (CommunityBoardHandler.getInstance().getHandler("_bbshubspots") != null) && (CommunityBoardHandler.getInstance().getHandler(L2HubKits.COMMAND) != null));
		final Player shopper = pick(spare, p -> p.getLevel() >= 20);
		if (shopper != null)
		{
			park(shopper);
			final Method shop = L2HubBoard.class.getDeclaredMethod("shop", Player.class, String[].class);
			shop.setAccessible(true);
			final String page = (String) shop.invoke(null, shopper, new String[]
			{
				"_bbshubshop"
			});
			Files.writeString(Path.of("./log/L2HubBoardShop.html"), page);
			check("shop: first page " + page.length() + " chars has kits and clan items", page.contains("bypass " + L2HubKits.COMMAND + "\"") && page.contains("_bbshubshop ms " + CLAN_LIST + " 0"));

			// Страницы GM-шопа идут за языком персонажа, не мира; главная и вложенная, кнопка языка на обеих версиях главной.
			final String language = shopper.getLang();
			shopper.setLang("en");
			final String english = (String) shop.invoke(null, shopper, new String[]
			{
				"_bbshubshop"
			});
			shopper.setLang("ru");
			final String russian = (String) shop.invoke(null, shopper, new String[]
			{
				"_bbshubshop"
			});
			final String russianWeapons = (String) shop.invoke(null, shopper, new String[]
			{
				"_bbshubshop",
				"1"
			});
			shopper.setLang(language);
			check("shop: pages follow the character's language", english.contains("value=\"Weapons\"") && russian.contains("value=\"Оружие\"") && russianWeapons.contains("value=\"Без грейда\""));
			check("shop: language button on both main pages", english.contains("bypass voice .lang") && russian.contains("bypass voice .lang"));
		}

		final Map<String, Predicate<Player>> roles = new java.util.LinkedHashMap<>();
		roles.put("fighter", p -> L2HubKits.kind(p).equals("SWORD") || L2HubKits.kind(p).equals("BLUNT"));
		roles.put("mage", p -> p.isMageClass() && (p.getLevel() >= 40));
		roles.put("archer", p -> L2HubKits.kind(p).equals("BOW"));
		roles.put("dagger", p -> L2HubKits.kind(p).equals("DAGGER") && (p.getLevel() >= 40));
		roles.put("kamael", p -> L2HubKits.kind(p).equals("CROSSBOW") || L2HubKits.kind(p).equals("ANCIENT") || L2HubKits.kind(p).equals("RAPIER"));
		roles.put("twohand", p -> L2HubKits.kind(p).equals("BIGSWORD") || L2HubKits.kind(p).equals("POLE") || L2HubKits.kind(p).equals("DUAL") || L2HubKits.kind(p).equals("FIST"));
		roles.put("young", p -> p.getLevel() < 20);
		for (Map.Entry<String, Predicate<Player>> role : roles.entrySet())
		{
			final Player player = pick(spare, role.getValue());
			if (player == null)
			{
				LOGGER.info(TAG + "kits: no hunter for " + role.getKey() + ".");
				continue;
			}
			park(player);
			kit(role.getKey(), player, "light");
		}

		// Самый тяжёлый набор на самом слабом по весу.
		final Player weakest = spare.stream().filter(p -> (p.getLevel() >= 40) && (L2HubKits.goods(p, 0, "heavy") != null)).min(Comparator.comparingInt(Player::getMaxLoad)).orElse(null);
		if (weakest == null)
		{
			LOGGER.info(TAG + "kits: no hunter for weakest.");
			return;
		}
		spare.remove(weakest);
		park(weakest);
		kit("weakest", weakest, "heavy");
	}

	/**
	 * Коробка набора в инвентаре: кому и на каком уровне, двойной клик, повторов нет.
	 */
	private static void boxes(List<Player> spare) throws Exception
	{
		check("boxes: level windows", (L2HubKits.boxGrade(1) == 0) && (L2HubKits.boxGrade(19) == 0) && (L2HubKits.boxGrade(20) == 1) && (L2HubKits.boxGrade(39) == 1) && (L2HubKits.boxGrade(40) == 2) && (L2HubKits.boxGrade(51) == 2) && (L2HubKits.boxGrade(52) == -1));
		for (EventType type : new EventType[]
		{
			EventType.ON_PLAYER_LOGIN,
			EventType.ON_PLAYER_LEVEL_CHANGED
		})
		{
			check("boxes: listens to " + type, Containers.Global().getListeners(type).stream().anyMatch(l -> l.getOwner().getClass().getSimpleName().equals("L2HubKitBoxes")));
		}
		boolean handled = true;
		for (int id : new int[]
		{
			8966,
			8967,
			8968,
			9130,
			9131,
			9132
		})
		{
			final IItemHandler handler = ItemHandler.getInstance().getHandler((EtcItem) ItemData.getInstance().getTemplate(id));
			handled &= (handler != null) && handler.getClass().getSimpleName().equals("L2HubKitBox");
		}
		check("boxes: all six open with our handler", handled);

		final Player player = pick(spare, p -> (L2HubKits.boxGrade(p.getLevel()) >= 0) && !L2HubKits.taken(p, L2HubKits.boxGrade(p.getLevel())));
		if (player == null)
		{
			LOGGER.info(TAG + "boxes: no hunter of a box level.");
			return;
		}
		park(player);
		final List<long[]> moved = unload(player);
		try
		{
			boxChecks(player);
		}
		finally
		{
			reload(player, moved);
		}
	}

	/**
	 * Макросы всех команд: лимиты клиента, отбор по обработчикам, выдача созданному раньше персонажу, удалённое не возвращается.
	 */
	private static void macros(List<Player> spare)
	{
		final InitialShortcutData data = InitialShortcutData.getInstance();
		final List<Macro> all = data.getGlobalMacros();
		final Set<String> names = new HashSet<>();
		boolean limits = true;
		Macro play = null;
		Macro expoff = null;
		for (Macro macro : all)
		{
			limits &= names.add(macro.getName().toLowerCase()) && (macro.getAcronym().length() <= 4) && ((macro.getId() < 10106) || (macro.getDescr().length() <= 32));
			play = macro.getId() == 10106 ? macro : play;
			expoff = macro.getId() == 10116 ? macro : expoff;
		}
		check("macros: " + all.size() + " on the bars, names unique, acronyms and descriptions in client limits", limits && (all.size() >= 30));
		check("macros: listens to login", Containers.Global().getListeners(EventType.ON_PLAYER_LOGIN).stream().anyMatch(l -> l.getOwner().getClass().getSimpleName().equals("L2HubMacros")));
		final Macro ghost = new Macro(0, 1, "ghost", "ghost", "GHST", List.of(new MacroCmd(0, MacroType.TEXT, 0, 0, ".nosuchcommand start")));
		final Macro stuck = new Macro(0, 1, "stuck", "stuck", "STCK", List.of(new MacroCmd(0, MacroType.TEXT, 0, 0, "/unstuck")));
		check("macros: no handler is dropped, a client command and .expoff stay", !data.isAvailable(ghost) && data.isAvailable(stuck) && (expoff != null) && data.isAvailable(expoff));
		check("macros: .play only where auto play is on", (play != null) && (data.isAvailable(play) == AutoPlayConfig.ENABLE_AUTO_PLAY));

		final Player player = pick(spare, p -> true);
		if (player == null)
		{
			LOGGER.info(TAG + "macros: no hunter.");
			return;
		}
		try
		{
			for (Macro macro : all)
			{
				player.getMacros().deleteMacro(macro.getId());
			}
			player.deleteShortcut(9, 1);
			final int bars = player.getAllShortcuts().size();
			player.getVariables().remove(InitialShortcutData.MACROS_GIVEN);
			// Разовая раскладка служебной панели (L2HubServiceBarV2, вклад пользователя) — не тема этой проверки: здесь только список Alt+R.
			player.getVariables().set("L2HubServiceBarV2", true);
			final int before = player.getMacros().getAllMacroses().size();
			final long available = all.stream().filter(data::isAvailable).count();
			data.giveMissingMacros(player);
			check("macros: a character from before gets " + available + " of " + all.size(), player.getMacros().getAllMacroses().size() == (before + available));
			check("macros: only to the Alt+R list, the bars stay as they were", (player.getShortcut(9, 1) == null) && (player.getAllShortcuts().size() == bars));
			player.getMacros().deleteMacro(10116);
			data.giveMissingMacros(player);
			check("macros: a deleted one does not come back", !player.getMacros().getAllMacroses().containsKey(10116) && (player.getShortcut(9, 1) == null));
		}
		finally
		{
			for (Macro macro : all)
			{
				player.getMacros().deleteMacro(macro.getId());
			}
			player.getVariables().remove(InitialShortcutData.MACROS_GIVEN);
		}
	}

	/**
	 * Первый пуск автобоя: боец с оружием, маг с заклинаниями, настройки игрока не трогаются. И роба набора в двух частях.
	 */
	private static void firstStart(List<Player> spare)
	{
		final Player fighter = pick(spare, p -> !p.isMageClass());
		if (fighter != null)
		{
			startCheck("fighter", fighter, true);
		}
		final Player mage = pick(spare, p -> p.isMageClass() && p.getAllSkills().stream().anyMatch(s -> s.isMagic() && s.isDamage() && (s.getCastRange() > 0)));
		if (mage != null)
		{
			startCheck("mage", mage, !AutoPlayConfig.ENABLE_AUTO_SKILL);
			final List<int[]> robe = L2HubKits.goods(mage, 0, "robe");
			check("kits: ng robe in two pieces", robe.stream().anyMatch(good -> good[0] == 1102) && robe.stream().anyMatch(good -> good[0] == 1105) && robe.stream().noneMatch(good -> good[0] == 431));
		}
	}

	private static void startCheck(String role, Player player, boolean weapon)
	{
		final List<Integer> actions = new ArrayList<>(player.getAutoUseSettings().getAutoActions());
		final List<Integer> skills = new ArrayList<>(player.getAutoUseSettings().getAutoSkills());
		final boolean pickup = player.getAutoPlaySettings().doPickup();
		try
		{
			player.getAutoUseSettings().getAutoActions().clear();
			player.getAutoUseSettings().getAutoSkills().clear();
			player.getAutoPlaySettings().setPickup(false);
			AutoPlay.firstStart(player);
			final boolean attacks = player.getAutoUseSettings().getAutoActions().contains(2);
			final int count = player.getAutoUseSettings().getAutoSkills().size();
			check("first start " + role + " (" + player.getPlayerClass() + "): attack " + attacks + ", skills " + count + ", loot", (attacks == weapon) && ((count == 0) == weapon) && player.getAutoPlaySettings().doPickup());
			player.getAutoUseSettings().getAutoActions().clear();
			player.getAutoUseSettings().getAutoActions().add(99);
			player.getAutoUseSettings().getAutoSkills().clear();
			AutoPlay.firstStart(player);
			check("first start " + role + ": own settings stay", (player.getAutoUseSettings().getAutoActions().size() == 1) && player.getAutoUseSettings().getAutoSkills().isEmpty());
		}
		finally
		{
			player.getAutoUseSettings().getAutoActions().clear();
			player.getAutoUseSettings().getAutoActions().addAll(actions);
			player.getAutoUseSettings().getAutoSkills().clear();
			player.getAutoUseSettings().getAutoSkills().addAll(skills);
			player.getAutoPlaySettings().setPickup(pickup);
		}
	}

	private static void boxChecks(Player player)
	{
		final int grade = L2HubKits.boxGrade(player.getLevel());
		final int id = L2HubKits.boxId(player, grade);
		final String armor = L2HubKits.armor(player);
		final String who = "boxes (" + player.getPlayerClass() + ", " + player.getLevel() + ", " + L2HubKits.kind(player) + ", " + armor + "): ";
		final IItemHandler handler = ItemHandler.getInstance().getHandler((EtcItem) ItemData.getInstance().getTemplate(id));
		final PlayerInventory bag = player.getInventory();

		L2HubKits.giveBox(player);
		check(who + "a hunter gets no box", bag.getInventoryItemCount(id, -1) == 0);
		check(who + "box put", L2HubKits.offerBox(player) && (bag.getInventoryItemCount(id, -1) == 1));
		check(who + "box only once", !L2HubKits.offerBox(player) && (bag.getInventoryItemCount(id, -1) == 1));

		final List<int[]> goods = L2HubKits.goods(player, grade, armor);
		final Map<Integer, Long> expected = new HashMap<>(counts(player, goods));
		for (int[] good : goods)
		{
			expected.merge(good[0], (long) good[1], Long::sum);
		}
		final boolean opened = handler.onItemUse(player, bag.getItemByItemId(id), false);
		check(who + "double click gives the kit, " + goods.size() + " kinds, and takes the box", opened && counts(player, goods).equals(expected) && L2HubKits.taken(player, grade) && (bag.getInventoryItemCount(id, -1) == 0));

		player.addItem(ItemProcessType.REWARD, id, 1, player, false);
		final boolean again = handler.onItemUse(player, bag.getItemByItemId(id), false);
		check(who + "kit already taken: the box goes, no goods", again && counts(player, goods).equals(expected) && (bag.getInventoryItemCount(id, -1) == 0));
		for (int[] good : goods)
		{
			player.destroyItemByItemId(ItemProcessType.DESTROY, good[0], good[1], player, false);
		}
	}

	/**
	 * Охотник приходит со своей сумкой, на копии мира она бывает забита. Наборы проверяются на разгруженном, вещи возвращаются.
	 */
	private static void kit(String role, Player player, String armor) throws Exception
	{
		final String who = "kits " + role + " (" + player.getPlayerClass() + ", " + player.getLevel() + ", " + L2HubKits.kind(player) + "): ";
		final PlayerInventory bag = player.getInventory();
		final int slots = bag.getNonQuestSize();
		final int load = bag.getTotalWeight();
		final List<long[]> moved = unload(player);
		final Map<String, Boolean> marks = new HashMap<>();
		LOGGER.info(TAG + who + "bag " + slots + " of " + player.getInventoryLimit() + " slots, weight " + load + " of " + player.getMaxLoad() + "; unloaded " + moved.size() + ": " + bag.getNonQuestSize() + " slots, weight " + bag.getTotalWeight() + "; ng " + armor + " kit needs " + L2HubKits.goods(player, 0, armor).size() + " slots, weight " + weight(L2HubKits.goods(player, 0, armor)) + ".");
		try
		{
			// Охотники в мире сами берут наборы, а база копии живёт между прогонами: отметки снимаются на проверку и возвращаются.
			for (String grade : L2HubKits.GRADES)
			{
				for (String name : new String[] { "L2HubKit_" + grade, "L2HubKitBox_" + grade })
				{
					marks.put(name, player.getVariables().getBoolean(name, false));
					player.getVariables().remove(name);
				}
			}
			kitChecks(who, role, player, armor);
		}
		finally
		{
			for (Map.Entry<String, Boolean> mark : marks.entrySet())
			{
				if (mark.getValue())
				{
					player.getVariables().set(mark.getKey(), true);
				}
				else
				{
					player.getVariables().remove(mark.getKey());
				}
			}
			reload(player, moved);
			check(who + "bag back: " + bag.getNonQuestSize() + " slots, weight " + bag.getTotalWeight(), (bag.getNonQuestSize() == slots) && (bag.getTotalWeight() == load));
		}
	}

	/**
	 * Вынести на склад всё, что не надето, кроме адены и квестового.
	 * @param player охотник в роли игрока
	 * @return что вынесено: objectId, itemId, количество, стакается ли
	 */
	private static List<long[]> unload(Player player)
	{
		final List<long[]> moved = new ArrayList<>();
		for (Item item : new ArrayList<>(player.getInventory().getItems()))
		{
			if (item.isEquipped() || item.isQuestItem() || (item.getId() == Inventory.ADENA_ID))
			{
				continue;
			}
			moved.add(new long[]
			{
				item.getObjectId(),
				item.getId(),
				item.getCount(),
				item.isStackable() ? 1 : 0
			});
			player.getInventory().transferItem(ItemProcessType.TRANSFER, item.getObjectId(), item.getCount(), player.getWarehouse(), player, null);
		}
		return moved;
	}

	private static void reload(Player player, List<long[]> moved)
	{
		for (long[] entry : moved)
		{
			// Стопка на складе могла слиться с прежней и сменить objectId: её ищем по itemId, штуки — по objectId.
			final Item item = entry[3] != 0 ? player.getWarehouse().getItemByItemId((int) entry[1]) : player.getWarehouse().getItemByObjectId((int) entry[0]);
			if (item != null)
			{
				player.getWarehouse().transferItem(ItemProcessType.TRANSFER, item.getObjectId(), entry[2], player.getInventory(), player, null);
			}
		}
	}

	private static long weight(List<int[]> goods)
	{
		long weight = 0;
		for (int[] good : goods)
		{
			weight += (long) ItemData.getInstance().getTemplate(good[0]).getWeight() * good[1];
		}
		return weight;
	}

	private static void kitChecks(String who, String role, Player player, String armor) throws Exception
	{
		final String page = L2HubKits.content(player, new String[]
		{
			L2HubKits.COMMAND
		});
		Files.writeString(Path.of("./log/L2HubBoardKits_" + role + ".html"), page);
		check(who + "page " + page.length() + " chars", page.length() < PAGE_LIMIT);
		overload(who, player, armor);
		for (int grade = 0; grade < L2HubKits.GRADES.length; grade++)
		{
			final List<int[]> goods = L2HubKits.goods(player, grade, armor);
			for (int[] good : goods)
			{
				if (ItemData.getInstance().getTemplate(good[0]) == null)
				{
					check(who + "no item " + good[0], false);
				}
			}
			final Map<Integer, Long> before = counts(player, goods);
			final boolean low = player.getLevel() < new int[]
			{
				1,
				20,
				40
			}[grade];
			final String answer = L2HubKits.take(player, grade, armor);
			if (low)
			{
				check(who + L2HubKits.GRADES[grade] + " refused for the level", (answer != null) && !L2HubKits.taken(player, grade) && counts(player, goods).equals(before));
				continue;
			}
			final Map<Integer, Long> expected = new HashMap<>(before);
			for (int[] good : goods)
			{
				expected.merge(good[0], (long) good[1], Long::sum);
			}
			check(who + L2HubKits.GRADES[grade] + " given, " + goods.size() + " kinds: " + answer, (answer == null) && counts(player, goods).equals(expected) && L2HubKits.taken(player, grade));
			final String again = L2HubKits.take(player, grade, armor);
			check(who + L2HubKits.GRADES[grade] + " only once", (again != null) && counts(player, goods).equals(expected));
			// Убрать выданное, иначе следующий грейд упрётся в вес: отказ по весу проверяет overload.
			for (int[] good : goods)
			{
				player.destroyItemByItemId(ItemProcessType.DESTROY, good[0], good[1], player, false);
			}
		}

		final boolean kamael = L2HubKits.kind(player).equals("ANCIENT") || L2HubKits.kind(player).equals("RAPIER") || L2HubKits.kind(player).equals("CROSSBOW");
		check(who + "heavy and robe " + (kamael ? "refused" : "exist"), kamael == (L2HubKits.goods(player, 0, "heavy") == null) && kamael == (L2HubKits.goods(player, 0, "robe") == null));
		final int[] shots = player.isMageClass() ? new int[] { 3947, 3948, 3949 } : new int[] { 1835, 1463, 1464 };
		boolean right = true;
		for (int grade = 0; grade < shots.length; grade++)
		{
			right &= L2HubKits.goods(player, grade, armor).stream().anyMatch(good -> good[1] == 1000);
			final int want = shots[grade];
			right &= L2HubKits.goods(player, grade, armor).stream().anyMatch(good -> (good[0] == want) && (good[1] == 1000));
		}
		check(who + "shots by class", right);
		final String kind = L2HubKits.kind(player);
		final int[] ammo = kind.equals("BOW") ? new int[] { 17, 1341, 1342 } : kind.equals("CROSSBOW") ? new int[] { 17, 9633, 9634 } : null;
		final int[] shields = { 625, 2493, 2497 };
		boolean gear = true;
		for (int grade = 0; grade < shields.length; grade++)
		{
			final List<int[]> goods = L2HubKits.goods(player, grade, armor);
			final int wantAmmo = ammo != null ? ammo[grade] : 0;
			final int wantShield = shields[grade];
			gear &= goods.stream().filter(good -> good[1] == 1000).count() == (ammo != null ? 2 : 1);
			gear &= (ammo == null) || goods.stream().anyMatch(good -> (good[0] == wantAmmo) && (good[1] == 1000));
			gear &= goods.stream().anyMatch(good -> good[0] == wantShield) == (kind.equals("SWORD") || kind.equals("BLUNT"));
		}
		check(who + "ammo and shield by weapon", gear);
		final String after = L2HubKits.content(player, new String[]
		{
			L2HubKits.COMMAND
		});
		Files.writeString(Path.of("./log/L2HubBoardKits_" + role + "_after.html"), after);
		check(who + "buttons of taken kits gone", player.getLevel() >= 40 ? !after.contains(" take ") : !after.contains(" take ng "));
	}

	/**
	 * Перегруженному набор не выдаётся, вещи не появляются, флаг «взял» не ставится: набор можно взять, разгрузившись.
	 * @param who начало строки проверки
	 * @param player охотник в роли игрока
	 * @param armor тип брони
	 */
	private static void overload(String who, Player player, String armor)
	{
		final PlayerInventory bag = player.getInventory();
		final List<int[]> goods = L2HubKits.goods(player, 0, armor);
		final long weight = weight(goods);
		int heaviest = goods.get(0)[0];
		for (int[] good : goods)
		{
			if (ItemData.getInstance().getTemplate(good[0]).getWeight() > ItemData.getInstance().getTemplate(heaviest).getWeight())
			{
				heaviest = good[0];
			}
		}
		final int slots = bag.getNonQuestSize();
		final int load = bag.getTotalWeight();
		// Пока оба условия верны, в сумке есть слот: сверх предела addItem бросил бы вещь на землю (AutoLootSlotLimit), и снять её было бы нечем.
		int added = 0;
		while (bag.validateWeight(weight) && bag.validateCapacity(goods.size()))
		{
			player.addItem(ItemProcessType.QUEST, heaviest, 1, player, false);
			added++;
		}
		final String by = bag.validateWeight(weight) ? "slots" : "weight";
		final Map<Integer, Long> before = counts(player, goods);
		final String answer = L2HubKits.take(player, 0, armor);
		check(who + "overloaded by " + by + " with " + added + " pieces: refused, nothing given, not marked: " + answer, (answer != null) && !L2HubKits.taken(player, 0) && counts(player, goods).equals(before));
		player.destroyItemByItemId(ItemProcessType.DESTROY, heaviest, added, player, false);
		check(who + "overload removed: " + bag.getNonQuestSize() + " slots, weight " + bag.getTotalWeight(), (bag.getNonQuestSize() == slots) && (bag.getTotalWeight() == load));
	}

	private static Map<Integer, Long> counts(Player player, List<int[]> goods)
	{
		final Map<Integer, Long> out = new HashMap<>();
		for (int[] good : goods)
		{
			out.put(good[0], player.getInventory().getInventoryItemCount(good[0], -1));
		}
		return out;
	}
}
