package br.com.agendaia.desktop.system;

import java.awt.AWTException;
import java.awt.MenuItem;
import java.awt.PopupMenu;
import java.awt.SystemTray;
import java.awt.TrayIcon;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;

/**
 * Ícone na bandeja do sistema (perto do relógio), com menu e notificações.
 *
 * <p>Os callbacks são chamados na thread do AWT; quem usa deve repassar para a thread do JavaFX.
 */
public final class TrayManager {

    private TrayIcon trayIcon;

    /** @return {@code false} quando o sistema não tem bandeja (aí a janela não deve sumir ao fechar). */
    public boolean install(Runnable onOpen, Runnable onNewEvent, Runnable onQuit) {
        if (!SystemTray.isSupported()) {
            return false;
        }
        PopupMenu menu = new PopupMenu();
        MenuItem open = new MenuItem("Abrir agenda");
        open.addActionListener(e -> onOpen.run());
        MenuItem create = new MenuItem("Novo compromisso...");
        create.addActionListener(e -> onNewEvent.run());
        MenuItem quit = new MenuItem("Sair");
        quit.addActionListener(e -> onQuit.run());
        menu.add(open);
        menu.add(create);
        menu.addSeparator();
        menu.add(quit);

        SystemTray tray = SystemTray.getSystemTray();
        int size = tray.getTrayIconSize().width;
        trayIcon = new TrayIcon(AppIcon.render(Math.max(16, size)), "Agenda IA", menu);
        trayIcon.setImageAutoSize(true);
        trayIcon.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (e.getButton() == MouseEvent.BUTTON1) {
                    onOpen.run();
                }
            }
        });
        try {
            tray.add(trayIcon);
            return true;
        } catch (AWTException e) {
            trayIcon = null;
            return false;
        }
    }

    public void notify(String title, String message) {
        if (trayIcon != null) {
            trayIcon.displayMessage(title, message, TrayIcon.MessageType.INFO);
        }
    }

    public void remove() {
        if (trayIcon != null) {
            SystemTray.getSystemTray().remove(trayIcon);
            trayIcon = null;
        }
    }
}
