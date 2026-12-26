package it.polimi.ingsw.networking;

import it.polimi.ingsw.controller.Controller;
import it.polimi.ingsw.network.client.Session;
import it.polimi.ingsw.network.client.SessionFactory;
import it.polimi.ingsw.network.common.packets.ErrorPacket;
import it.polimi.ingsw.network.common.packets.Packet;
import it.polimi.ingsw.network.server.ConnectionManager;
import it.polimi.ingsw.network.server.lobby.GameLobby;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.Socket;

public class NetworkTest {
    private ConnectionManager connectionManager;

    private final String LOCALHOST = "127.0.0.1";
    private final int SOCKET_PORT = 12345;
    private final int RMI_PORT = 1099;

    @BeforeEach
    public void setUp() throws IOException {
        connectionManager = ConnectionManager.create(SOCKET_PORT, RMI_PORT);
    }

    @AfterEach
    public void tearDown() throws Exception {
        connectionManager.close();
        connectionManager = null;
        waitForPortRelease(SOCKET_PORT, 1000);
        waitForPortRelease(RMI_PORT, 1000);
    }

    private void waitForUsername(String username) throws Exception {
        assertEventually(5000, () -> Assertions.assertTrue(connectionManager.hasPlayer(username),
                "Player " + username + " was not registered in time"));
    }

    private void waitForPlayerInLobby(String lobbyId, String username) throws Exception {
        assertEventually(5000, () -> {
            GameLobby lobby = connectionManager.getGameLobby(lobbyId);
            Assertions.assertNotNull(lobby, "Lobby " + lobbyId + " was not created in time");
            Assertions.assertNotNull(lobby.getController().getPlayer(username),
                    "Player " + username + " did not join lobby " + lobbyId + " in time");
        });
    }

    private void waitForPortRelease(int port, long timeoutMs) throws Exception {
        long deadline = System.currentTimeMillis() + timeoutMs;
        while (System.currentTimeMillis() < deadline) {
            try (Socket _ = new Socket(LOCALHOST, port)) {
            } catch (IOException _) {
                return;
            }
            Thread.sleep(10);
        }

        throw new Exception("Port " + port + " was not released within the timeout");
    }

    @Test
    public void tryConnection() throws Exception {
        Session s1 = SessionFactory.createSocketSession(LOCALHOST, SOCKET_PORT, this::assertNoErrors);
        Assertions.assertNotNull(s1);

        s1.setUsername("andrea");
        waitForUsername("andrea");
        s1.setLobby("test", 2);
        waitForPlayerInLobby("test", "andrea");

        Session s2 = SessionFactory.createRMISession(LOCALHOST, RMI_PORT, this::assertNoErrors);
        Assertions.assertNotNull(s2);

        s2.setUsername("tommaso");
        s2.setLobby("test", 0);
        waitForPlayerInLobby("test", "tommaso");
    }

    @Test
    public void disconnectionTest() throws Exception {
        Session[] sessions = new Session[4];

        for (int i = 0; i < sessions.length; i++) {

            sessions[i] = i % 2 == 0 ?
                    SessionFactory.createRMISession(LOCALHOST, RMI_PORT, this::assertNoErrors) :
                    SessionFactory.createSocketSession(LOCALHOST, SOCKET_PORT, this::assertNoErrors);

            sessions[i].setUsername("user" + i);
            waitForUsername("user" + i);
            sessions[i].setLobby("test", 5);

            Assertions.assertNotNull(sessions[i]);
        }
        waitForPlayerInLobby("test", "user0");
        waitForPlayerInLobby("test", "user1");
        waitForPlayerInLobby("test", "user2");
        waitForPlayerInLobby("test", "user3");

        for (Session session : sessions) {
            Assertions.assertDoesNotThrow(session::disconnect);
        }

        for (Session session : sessions) {
            assertEventuallyDisconnected(session, 1000);
        }
    }

    @Test
    public void invalidUsername() throws Exception {
        Session s1 = SessionFactory.createSocketSession(LOCALHOST, SOCKET_PORT, this::assertNoErrors);
        Assertions.assertNotNull(s1);
        s1.setUsername("andrea");
        waitForUsername("andrea");

        Session s2 = SessionFactory.createRMISession(LOCALHOST, RMI_PORT, this::assertErrors);
        Assertions.assertNotNull(s2);
        s2.setUsername("andrea");

        assertStillConnected(s1, 5000);
    }

    @Test
    public void shutdownServerMultipleLobbies() throws Exception {
        Session s1 = SessionFactory.createSocketSession(LOCALHOST, SOCKET_PORT, this::assertNoErrors);
        Assertions.assertNotNull(s1);
        s1.setUsername("andrea");
        waitForUsername("andrea");
        s1.setLobby("test", 5);
        waitForPlayerInLobby("test", "andrea");

        Session s2 = SessionFactory.createRMISession(LOCALHOST, RMI_PORT, this::assertNoErrors);
        Assertions.assertNotNull(s2);
        s2.setUsername("tommaso");
        s2.setLobby("test", 0);
        waitForPlayerInLobby("test", "tommaso");

        Session s3 = SessionFactory.createSocketSession(LOCALHOST, SOCKET_PORT, this::assertNoErrors);
        Assertions.assertNotNull(s3);
        s3.setUsername("mario");
        waitForUsername("mario");
        s3.setLobby("test2", 5);
        waitForPlayerInLobby("test2", "mario");

        Session s4 = SessionFactory.createRMISession(LOCALHOST, RMI_PORT, this::assertNoErrors);
        Assertions.assertNotNull(s4);
        s4.setUsername("luigi");
        s4.setLobby("test2", 0);
        waitForPlayerInLobby("test2", "luigi");

        connectionManager.close();

        assertEventuallyDisconnected(s1, 5000);
        assertEventuallyDisconnected(s2, 5000);
        assertEventuallyDisconnected(s3, 5000);
        assertEventuallyDisconnected(s4, 5000);
    }

    @Test
    public void shutdownServerInGame() throws Exception {
        Session s1 = SessionFactory.createSocketSession(LOCALHOST, SOCKET_PORT, this::assertNoErrors);
        Assertions.assertNotNull(s1);
        s1.setUsername("andrea");
        waitForUsername("andrea");
        s1.setLobby("test", 2);
        waitForPlayerInLobby("test", "andrea");

        Session s2 = SessionFactory.createRMISession(LOCALHOST, RMI_PORT, this::assertNoErrors);
        Assertions.assertNotNull(s2);
        s2.setUsername("tommaso");
        s2.setLobby("test", 2);

        GameLobby lobby = connectionManager.getGameLobby("test");
        Assertions.assertNotNull(lobby);

        Controller controller = lobby.getController();
        Assertions.assertNotNull(controller);

        assertEventually(5000, () -> Assertions.assertTrue(controller.hasGameStarted()));
    }

    @Test
    public void invalidLobby() throws Exception {
        Session s1 = SessionFactory.createSocketSession(LOCALHOST, SOCKET_PORT, this::assertErrors);
        Assertions.assertNotNull(s1);
        s1.setUsername("andrea");
        waitForUsername("andrea");
        s1.setLobby("", 2);

        Session s2 = SessionFactory.createRMISession(LOCALHOST, RMI_PORT, this::assertErrors);
        Assertions.assertNotNull(s2);
        s2.setUsername("tommaso");
        s2.setLobby("", 0);

        assertEventuallyDisconnected(s1, 1000);
        assertEventuallyDisconnected(s2, 1000);
    }

    @Test
    public void invalidLobbySize() throws Exception {
        Session s1 = SessionFactory.createSocketSession(LOCALHOST, SOCKET_PORT, this::assertErrors);
        Assertions.assertNotNull(s1);
        s1.setUsername("andrea");
        waitForUsername("andrea");
        s1.setLobby("test", 0);

        Session s2 = SessionFactory.createRMISession(LOCALHOST, RMI_PORT, this::assertErrors);
        Assertions.assertNotNull(s2);
        s2.setUsername("tommaso");
        s2.setLobby("test", 10);
        assertEventuallyDisconnected(s1, 1000);
        assertEventuallyDisconnected(s2, 1000);
    }

    @Test
    public void invalidUsernameFormat() throws Exception {
        Session s1 = SessionFactory.createSocketSession(LOCALHOST, SOCKET_PORT, this::assertErrors);
        Assertions.assertNotNull(s1);
        s1.setUsername(" ");
        s1.setLobby("test", 2);

        Session s2 = SessionFactory.createRMISession(LOCALHOST, RMI_PORT, this::assertNoErrors);
        Assertions.assertNotNull(s2);
        s2.setUsername("");
        s2.setLobby("test", 2);

        assertEventuallyDisconnected(s1, 1000);
        assertEventuallyDisconnected(s2, 1000);
    }

    @Test
    public void duplicateUsername() throws Exception {
        Session s1 = SessionFactory.createSocketSession(LOCALHOST, SOCKET_PORT, this::assertNoErrors);
        Assertions.assertNotNull(s1);
        s1.setUsername("andrea");
        waitForUsername("andrea");

        Session s2 = SessionFactory.createRMISession(LOCALHOST, RMI_PORT, this::assertNoErrors);
        Assertions.assertNotNull(s2);
        s2.setUsername("andrea");

        assertEventuallyDisconnected(s2, 5000);
        assertStillConnected(s1, 5000);
    }

    @Test
    public void cannotJoinInGameLobby() throws Exception {
        Session s1 = SessionFactory.createSocketSession(LOCALHOST, SOCKET_PORT, this::assertNoErrors);
        Assertions.assertNotNull(s1);
        s1.setUsername("andrea");
        waitForUsername("andrea");
        s1.setLobby("test", 2);
        waitForPlayerInLobby("test", "andrea");

        Session s2 = SessionFactory.createRMISession(LOCALHOST, RMI_PORT, this::assertNoErrors);
        Assertions.assertNotNull(s2);
        s2.setUsername("tommaso");
        s2.setLobby("test", 2);
        waitForPlayerInLobby("test", "tommaso");

        Session s3 = SessionFactory.createSocketSession(LOCALHOST, SOCKET_PORT, this::assertErrors);
        Assertions.assertNotNull(s3);

        s3.setUsername("lorenzo");
        s3.setLobby("test", 2);
    }

    private void assertEventuallyDisconnected(Session session, long timeoutMs) throws Exception {
        assertEventually(timeoutMs, () -> {
            try {
                session.isConnected();
            } catch (Exception e) {
                return;
            }
        });
    }

    private void assertStillConnected(Session session, long timeoutMs) throws Exception {
        assertEventually(timeoutMs, () -> {
            try {
                Assertions.assertTrue(session.isConnected());
            } catch (Exception e) {
                Assertions.fail("Session threw an exception while checking connection");
            }
        });
    }

    private void assertNoErrors(Packet packet) {
        Assertions.assertFalse(packet instanceof ErrorPacket);
    }

    private void assertErrors(Packet packet) {
        Assertions.assertInstanceOf(ErrorPacket.class, packet);
    }

    private void assertEventually(long timeoutMs, Runnable assertion) throws Exception {
        long deadline = System.currentTimeMillis() + timeoutMs;
        while (System.currentTimeMillis() < deadline) {
            try {
                assertion.run();
                return;
            } catch (AssertionError _) {
            }
            Thread.sleep(10);
        }
        assertion.run();
    }
}
