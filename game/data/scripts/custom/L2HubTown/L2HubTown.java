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
package custom.L2HubTown;

import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Properties;
import java.util.logging.Logger;

import org.l2jmobius.commons.threads.ThreadPool;
import org.l2jmobius.gameserver.data.SpawnTable;
import org.l2jmobius.gameserver.entity.World;
import org.l2jmobius.gameserver.entity.actor.Npc;
import org.l2jmobius.gameserver.entity.spawns.Spawn;
import org.l2jmobius.gameserver.geoengine.GeoEngine;

/**
 * L2Hub: выключатели городских NPC мода 0003 (config/Custom/L2HubTown.ini): {@code TownBuffer} — схем-баффер (50008), {@code TownGmShop} — GM-шоп (50010)
 * у гейткиперов (спавн — data/spawns/Custom/L2HubTownNpcs.xml). Выключено — NPC убираются из мира, когда спавны загружены (спавны поднимаются после скриптов);
 * баффер и GM-шоп на доске Alt+B тогда тоже отвечают «выключен» (L2HubBoard читает тот же файл). Применяется при старте гейма — ключи правит окно лаунчера
 * («Настройки сервера», режимы «Хардкор» и другие).
 * @author L2Hub
 */
public class L2HubTown
{
	private static final Logger LOGGER = Logger.getLogger(L2HubTown.class.getName());
	private static final Path CONFIG = Paths.get("./config/Custom/L2HubTown.ini");
	private static final int TOWN_BUFFER = 50008;
	private static final int TOWN_SHOP = 50010;
	private static final int NOBLESSE_MASTER = 1003000;
	private static final int NOBLESSE_GAP = 40;
	private static final long FIRST_DELAY = 15_000;
	private static final long RETRY_DELAY = 15_000;
	private static final int ATTEMPTS = 20;

	private final boolean _buffer;
	private final boolean _shop;
	private final boolean _noblesse;

	private L2HubTown(boolean buffer, boolean shop, boolean noblesse)
	{
		_buffer = buffer;
		_shop = shop;
		_noblesse = noblesse;
		ThreadPool.schedule(() -> run(1), FIRST_DELAY);
	}

	private void run(int attempt)
	{
		final SpawnTable table = SpawnTable.getInstance();
		if ((table.getSpawnCount(TOWN_BUFFER) == 0) && (table.getSpawnCount(TOWN_SHOP) == 0) && (attempt < ATTEMPTS))
		{
			ThreadPool.schedule(() -> run(attempt + 1), RETRY_DELAY);
			return;
		}
		if (_noblesse)
		{
			LOGGER.info("L2HubTown: TownNoblesse = True — мастер дворянства у гейткиперов: " + spawnNoblesse() + " NPC.");
		}
		if (!_buffer)
		{
			LOGGER.info("L2HubTown: TownBuffer = False — баффер у гейткиперов убран: " + remove(TOWN_BUFFER) + " NPC.");
		}
		if (!_shop)
		{
			LOGGER.info("L2HubTown: TownGmShop = False — GM-шоп у гейткиперов убран: " + remove(TOWN_SHOP) + " NPC.");
		}
	}

	/**
	 * Мастер дворянства (NoblessMaster Mobius, 1003000) — у каждого гейткипера рядом с баффером. Сначала по другую сторону
	 * баффера от GM-шопа (за шопом стоит менеджер L2 Day), потом по бокам и наискосок от шопа: точка по геодате — перепад не
	 * больше 32, от баффера дойти можно, рядом нет другого NPC (городские фейки бродят и не в счёт). Нет места нигде — город
	 * пропускается с предупреждением, сколько точек отбито и чем.
	 * @return сколько поставлено
	 */
	private static int spawnNoblesse()
	{
		int placed = 0;
		for (Spawn bufferSpawn : new ArrayList<>(SpawnTable.getInstance().getSpawns(TOWN_BUFFER)))
		{
			final Npc buffer = bufferSpawn.getLastSpawn();
			if (buffer == null)
			{
				continue;
			}
			Npc shop = null;
			for (Spawn shopSpawn : SpawnTable.getInstance().getSpawns(TOWN_SHOP))
			{
				final Npc candidate = shopSpawn.getLastSpawn();
				if ((candidate != null) && (buffer.calculateDistance2D(candidate) < 400) && ((shop == null) || (buffer.calculateDistance2D(candidate) < buffer.calculateDistance2D(shop))))
				{
					shop = candidate;
				}
			}
			if ((shop == null) || (buffer.calculateDistance2D(shop) < 1))
			{
				LOGGER.warning("L2HubTown: у баффера " + buffer.getX() + ", " + buffer.getY() + " нет GM-шопа рядом — мастер дворянства не поставлен.");
				continue;
			}
			final double gap = buffer.calculateDistance2D(shop);
			final double ux = (buffer.getX() - shop.getX()) / gap;
			final double uy = (buffer.getY() - shop.getY()) / gap;
			// {вдоль «от шопа», поперёк, во сколько расстояний баффер—шоп}: от шопа, по бокам, наискосок от шопа
			final double[][] tries = { { 1, 0, 1 }, { 1, 0, 1.5 }, { 1, 0, 2 }, { 0, 1, 1 }, { 0, -1, 1 }, { 0, 1, 1.5 }, { 0, -1, 1.5 }, { 0.7071, 0.7071, 1 }, { 0.7071, -0.7071, 1 }, { 0.7071, 0.7071, 1.5 }, { 0.7071, -0.7071, 1.5 } };
			int steep = 0;
			int wall = 0;
			int busy = 0;
			boolean done = false;
			for (double[] t : tries)
			{
				final int x = buffer.getX() + (int) Math.round(((t[0] * ux) - (t[1] * uy)) * gap * t[2]);
				final int y = buffer.getY() + (int) Math.round(((t[0] * uy) + (t[1] * ux)) * gap * t[2]);
				final int z = GeoEngine.getInstance().getHeight(x, y, buffer.getZ());
				if (Math.abs(z - buffer.getZ()) > 32)
				{
					steep++;
					continue;
				}
				if (!GeoEngine.getInstance().canMoveToTarget(buffer.getX(), buffer.getY(), buffer.getZ(), x, y, z, buffer.getInstanceId()))
				{
					wall++;
					continue;
				}
				if (!World.getVisibleObjectsInRange(buffer, Npc.class, 600, npc -> !npc.isFakePlayer() && (npc.calculateDistance2D(x, y, z) < NOBLESSE_GAP)).isEmpty())
				{
					busy++;
					continue;
				}
				try
				{
					final Spawn spawn = new Spawn(NOBLESSE_MASTER);
					spawn.setXYZ(x, y, z);
					spawn.setHeading(buffer.getHeading());
					spawn.setAmount(1);
					spawn.setRespawnDelay(60);
					SpawnTable.getInstance().addSpawn(spawn);
					spawn.init();
					placed++;
				}
				catch (Exception e)
				{
					LOGGER.warning("L2HubTown: мастер дворянства не поставлен у " + x + ", " + y + ": " + e.getMessage());
				}
				done = true;
				break;
			}
			if (!done)
			{
				LOGGER.warning("L2HubTown: мастеру дворянства нет места у баффера " + buffer.getX() + ", " + buffer.getY() + ": из " + tries.length + " точек перепад высоты у " + steep + ", не дойти — " + wall + ", занято — " + busy + ".");
			}
		}
		return placed;
	}
	
	private static int remove(int npcId)
	{
		int removed = 0;
		for (Spawn spawn : new ArrayList<>(SpawnTable.getInstance().getSpawns(npcId)))
		{
			spawn.stopRespawn();
			for (Npc npc : new ArrayList<>(spawn.getSpawnedNpcs()))
			{
				npc.deleteMe();
				removed++;
			}
			SpawnTable.getInstance().removeSpawn(spawn);
		}
		return removed;
	}

	/**
	 * @param key TownBuffer, TownGmShop или TownNoblesse
	 * @return включено (нет файла или ключа — включено)
	 */
	public static boolean isOn(String key)
	{
		if (!Files.isRegularFile(CONFIG))
		{
			return true;
		}
		try (Reader reader = Files.newBufferedReader(CONFIG, StandardCharsets.UTF_8))
		{
			final Properties properties = new Properties();
			properties.load(reader);
			return !"false".equalsIgnoreCase(properties.getProperty(key, "True").trim());
		}
		catch (Exception e)
		{
			return true;
		}
	}

	public static void main(String[] args)
	{
		final boolean buffer = isOn("TownBuffer");
		final boolean shop = isOn("TownGmShop");
		final boolean noblesse = isOn("TownNoblesse");
		if (!buffer || !shop || noblesse)
		{
			new L2HubTown(buffer, shop, noblesse);
		}
	}
}
