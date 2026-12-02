/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package WS3DCoppelia.model;

import WS3DCoppelia.util.Constants;
import WS3DCoppelia.util.Constants.*;
import co.nstant.in.cbor.CborException;
import com.coppeliarobotics.remoteapi.zmq.RemoteAPIObjects;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.util.Base64;
import javax.imageio.ImageIO;

/**
 * Class that encapsulate the agent information and its available actions.
 *
 * @author bruno
 */
public class Creature extends Identifiable {
    private RemoteAPIObjects._sim sim;
    private long agentHandle;
    private long worldScript;
    private long agentScript;
    private int index;

    private List<Double> pos;
    private double vel = 0.02;
    private List<Double> ori;
    private double fuel;
    private List<Identifiable> thingsInVision = Collections.synchronizedList(new ArrayList());
    private Bag bag = new Bag();
    private int score = 0;
    private Leaflet[] leaflets = new Leaflet[Constants.NUM_LEAFLET_PER_AGENTS];
    private Color color;
    private List<Double> currColor;

    private boolean initialized = false;
    private double fovAngle = 0.5;
    private int maxFov = 100;
    private boolean rotate = false;
    private final double xLimit;
    private final double yLimit;

    private Map<String, Object> commandQueue = Collections.synchronizedMap(new LinkedHashMap());
    private boolean isNPC = false;
    private boolean remove = false;
    public boolean removed = false;

    private volatile String latestImageBase64 = "0 0 ";
    /**
     * @param sim_   The CoppeliaSim api connector.
     * @param x      Initial x coordinate.
     * @param y      Initial y coordinate.
     * @param width  Environment width for determining movement limits.
     * @param heigth Environment height for determining movement limits.
     */
    public Creature(RemoteAPIObjects._sim sim_, double x, double y, double width, double heigth, int index_) {
        color = Color.AGENT_GREEN;
        currColor = color.rgb();
        sim = sim_;
        pos = Arrays.asList(new Double[]{x, y,  0.16});
        ori = Arrays.asList(new Double[]{ 0.0,  0.0,  0.0});
        xLimit = width;
        yLimit = heigth;
        for (int i = 0; i < Constants.NUM_LEAFLET_PER_AGENTS; i++) {
            leaflets[i] = new Leaflet();
        }
        index = index_;
    }

    public Creature(RemoteAPIObjects._sim sim_, double x, double y, double width, double heigth, Color color_, int index_) {
        color = color_;
        currColor = color.rgb();
        sim = sim_;
        pos = Arrays.asList(new Double[]{x, y,  0.16});
        ori = Arrays.asList(new Double[]{ 0.0,  0.0,  0.0});
        xLimit = width;
        yLimit = heigth;
        for (int i = 0; i < Constants.NUM_LEAFLET_PER_AGENTS; i++) {
            leaflets[i] = new Leaflet();
        }
        index = index_;
    }

    public Creature(RemoteAPIObjects._sim sim_, double x, double y, double width, double heigth, Color color_, double pitch, int index_) {
        color = color_;
        currColor = color.rgb();
        sim = sim_;
        pos = Arrays.asList(new Double[]{x, y,  0.16});
        ori = Arrays.asList(new Double[]{ 0.0,  0.0,  pitch});
        xLimit = width;
        yLimit = heigth;
        for (int i = 0; i < Constants.NUM_LEAFLET_PER_AGENTS; i++) {
            leaflets[i] = new Leaflet();
        }
        index = index_;
    }
    private void init() {
        try {
            String modelPath = System.getProperty("user.dir") + "/agent_model.ttm";
            System.out.println("Carregando modelo de: " + modelPath);
            agentHandle = sim.loadModel(modelPath);
            //agentHandle = sim.loadModel(System.getProperty("user.dir") + "/agent_model.ttm");

            Object[] response = sim.callScriptFunction("init_agent", worldScript, agentHandle, getId(), pos, ori, Constants.BASE_SCRIPT, color.rgb(), isNPC ? "True" : "False");
            agentScript = (long) response[0];
        } catch (CborException ex) {
            Logger.getLogger(Creature.class.getName()).log(Level.SEVERE, null, ex);
        }
    }

    private void updateState(List<Thing> inWorldThings, List<Creature> inWorldAgents) {
        if (remove) {
            try {
                long childHandle = sim.getObjectChild(agentHandle, 0);
                while (childHandle != -1){
                    sim.removeObjects(Arrays.asList(new Object[]{childHandle}));
                    childHandle = sim.getObjectChild(agentHandle, 0);
                }
                sim.removeObjects(Arrays.asList(new Object[]{agentHandle}));
                removed = true;
            } catch (CborException ex) {
                Logger.getLogger(Creature.class.getName()).log(Level.SEVERE, null, ex);
            }
        } else {
            List<Object> objectsInVision = new ArrayList<Object>();
            try {
                if (isNPC) {
                    Object[] response = sim.callScriptFunction("status", agentScript, score, new ArrayList<>(), color.hls());
                    List<Object> response0 = (List<Object>) response[0];
                    if (response0.get(0) instanceof List){
                        pos = (List<Double>) response0.get(0);
                    } else {
                        pos = new ArrayList<>();
                        for (Object dim : response0){
                            pos.add(Double.parseDouble(dim.toString()));
                        }
                    }
                    ori = (List<Double>) response[1];
                    objectsInVision = (List<Object>) response[3];
                    List<Thing> thingsSeen = new ArrayList<>();
                    synchronized (inWorldThings) {
                        for (Thing thing : inWorldThings) {
                            if (thing.isIncluded(objectsInVision)) {
                                thingsSeen.add(thing);
                            }
                        }
                    }
                    synchronized (thingsInVision) {
                        thingsInVision.clear();
                        thingsInVision.addAll(thingsSeen);
                    }
                } else {
                    List<List<Integer>> leafletInfo = new ArrayList<>();
                    List<Integer> bagInfo = new ArrayList<>();
                    for (JewelTypes jewel : JewelTypes.values()) {
                        bagInfo.add(bag.getTotalCountOf(jewel));
                    }
                    leafletInfo.add(bagInfo);

                    for (Leaflet l : leaflets) {
                        List<Integer> lInfo = new ArrayList<>();
                        for (JewelTypes jewel : JewelTypes.values()) {
                            lInfo.add(l.getRequiredAmountOf(jewel));
                        }
                        lInfo.add(l.isDelivered() ? 1 : 0);
                        lInfo.add(l.getPayment());
                        leafletInfo.add(lInfo);
                    }
                    Object[] responseObject = sim.callScriptFunction("status", agentScript, score, leafletInfo, color.hls());
                    List<Object> response = (List<Object>) responseObject[0];
                    if (response.get(0) instanceof Long){
                        pos = new ArrayList<>();
                        for (Object dim : response){
                            pos.add(Double.parseDouble(dim.toString()));
                        }
                    } else {
                        pos = (List<Double>) response.get(0);
                    }
                    ori = (List<Double>) response.get(1);
                    fuel = (double) response.get(2);
                    objectsInVision = (List<Object>) response.get(3);
                    currColor = (List<Double>) response.get(4);

                    List<Identifiable> thingsSeen = new ArrayList<>();
                    synchronized (inWorldThings) {
                        for (Thing thing : inWorldThings) {
                            if (thing.isIncluded(objectsInVision) && !thing.isHidden()) {
                                thingsSeen.add(thing);
                            }
                        }
                    }
                    synchronized (inWorldAgents) {
                        for (Creature agent : inWorldAgents) {
                            if (agent.initialized)
                                if (agent.isIncluded(objectsInVision)) {
                                    thingsSeen.add(agent);
                                }
                        }
                    }

                    synchronized (thingsInVision) {
                        thingsInVision.clear();
                        thingsInVision.addAll(thingsSeen);
                    }
                    try {
                        Object[] camResp = sim.callScriptFunction("get_camera_image", agentScript);
                        if (camResp != null && camResp.length > 0) {
                            List<Object> data = (camResp[0] instanceof List)
                                    ? (List<Object>) camResp[0]
                                    : Arrays.asList(camResp);

                            if (data.size() >= 3) {
                                int width = ((Number) data.get(0)).intValue();
                                int height = ((Number) data.get(1)).intValue();
                                String rawB64 = String.valueOf(data.get(2));

                                if (width > 0 && height > 0 && !rawB64.isEmpty()) {
                                    byte[] rawRgb = Base64.getDecoder().decode(rawB64);
                                    BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_3BYTE_BGR);
                                    for (int y = 0; y < height; y++) {
                                        for (int x = 0; x < width; x++) {
                                            int srcIdx = ((height - 1 - y) * width + x) * 3;
                                            int r = rawRgb[srcIdx] & 0xFF;
                                            int g = rawRgb[srcIdx + 1] & 0xFF;
                                            int b = rawRgb[srcIdx + 2] & 0xFF;
                                            image.setRGB(x, y, (r << 16) | (g << 8) | b);
                                        }
                                    }
                                    ByteArrayOutputStream baos = new ByteArrayOutputStream();
                                    ImageIO.write(image, "jpg", baos);
                                    latestImageBase64 = width + " " + height + " " + Base64.getEncoder().encodeToString(baos.toByteArray());
                                } else {
                                    System.out.println("Camera retornou vazio: width=" + width + " height=" + height);
                                }
                            }
                        }
                    } catch (Exception e) {
                        Logger.getLogger(Creature.class.getName()).log(Level.WARNING, "Erro ao atualizar frame da camera", e);
                    }
                }
            } catch (CborException ex) {
                Logger.getLogger(Creature.class.getName()).log(Level.SEVERE, null, ex);
            } catch (ArrayIndexOutOfBoundsException | ClassCastException ex) {
                Logger.getLogger(Creature.class.getName()).log(Level.WARNING, "Agent missed an update step");
            }

        }

    }

    private void execCommands(List<Thing> inWorldThings) {
        synchronized (commandQueue) {
            List<String> executed = new ArrayList<>();
            for (String command : commandQueue.keySet()) {
                executed.add(command);
                Thing thing = null;
                switch (command) {
                    case "move":
                        this.execMove((List<Double>) commandQueue.get(command));
                        break;
                    case "moveForward":
                        this.execMoveForward((Double) commandQueue.get(command));
                        break;
                    case "eat":
                        thing = getThing(command, inWorldThings);
                        if (thing != null)
                            if (thing.isFood())
                                this.execEatIt(thing);
                        break;
                    case "rotate":
                        if (rotate) {
                            List<Object> params = (List<Object>) commandQueue.get(command);
                            this.execRotate(params);
                            double linVel = (double) params.get(2);
                            if (linVel != 0)
                                this.execMoveForward(linVel);
                            executed.remove(command);
                        }
                        break;
                    case "sackIt":
                        thing = getThing(command, inWorldThings);
                        if (thing != null)
                            this.execSackIt(thing);
                        break;
                    case "deliver":
                        System.out.println("Exec Deliver");
                        this.execDeliver((Integer) commandQueue.get(command));
                        break;
                    case "start":
                        this.execStart();
                        break;
                    case "stop":
                        this.execStop();
                        break;
                    case "hide":
                        thing = getThing(command, inWorldThings);
                        if (thing != null)
                            this.execHide(thing);
                        break;
                    case "unhide":
                        thing = getThing(command, inWorldThings);
                        if (thing != null)
                            this.execUnhide(thing);
                        break;
                    case "refill":
                        this.execRefill();
                        break;

                    default:
                }
            }
            for (String c : executed)
                commandQueue.remove(c);
        }
    }

    private Thing getThing(String command, List<Thing> inWorldThings) {
        if (commandQueue.get(command) instanceof Integer)
            return inWorldThings.stream()
                    .filter(e -> e.checkId((int) commandQueue.get(command)))
                    .findFirst()
                    .orElse(null);
        else
            return  (Thing) commandQueue.get(command);
    }

    public void run(List<Thing> inWorldThings, List<Creature> inWorldAgents, long worldScript_, int index) {
        this.index = index;
        if (!initialized) {
            worldScript = worldScript_;
            this.init();
            initialized = true;
        } else {
            this.updateState(inWorldThings, inWorldAgents);
            this.execCommands(inWorldThings);
        }
    }

    /**
     * Command to control creature movement through the environment.
     *
     * @param x The x coordinate of the destination.
     * @param y The y coordinate of the destination.
     */
    public void moveTo(double v, double x, double y) {
        synchronized (commandQueue) {
            commandQueue.put("move", Arrays.asList(new Double[]{v, x, y}));
        }
    }

    public void moveForward(double v) {
        synchronized (commandQueue) {
            commandQueue.put("moveForward", v);
        }
    }

    /**
     * Command for agent to consume a food from the environment.
     *
     * @param thing The object instance of the food to be consumed.
     */
    public void eatIt(Thing thing) {
        synchronized (commandQueue) {
            if (thing.isFood())
                commandQueue.put("eat", thing);
        }
    }

    /**
     * Command for agent to consume a food from the environment.
     *
     * @param thingId The ID of the food to be consumed.
     */
    public void eatIt(int thingId) {
        synchronized (commandQueue) {
            commandQueue.put("eat", thingId);
        }
    }

    /**
     * Command the agent to rotate along its own axis.
     */
    public void rotate() {
        synchronized (commandQueue) {
            commandQueue.put("rotate", Arrays.asList(1, 0.02));
        }
        rotate = true;
    }

    public void rotate(boolean clockwise) {
        synchronized (commandQueue) {
            commandQueue.put("rotate", Arrays.asList(clockwise?1:0, 0.02, 0.0));
        }
        rotate = true;
    }

    public void rotate(boolean clockwise, double vel) {
        synchronized (commandQueue) {
            commandQueue.put("rotate", Arrays.asList(clockwise?1:0, vel, 0.0));
        }
        rotate = true;
    }

    public void rotate(boolean clockwise, double vel, double linVel) {
        synchronized (commandQueue) {
            commandQueue.put("rotate", Arrays.asList(clockwise?1:0, vel, linVel));
        }
        rotate = true;
    }

    /**
     * Command the agent to stop its movement.
     */
    public void stop() {
        synchronized (commandQueue) {
            commandQueue.put("stop", "");
        }
    }

    /**
     * Command to insert an object inside the agent Bag
     *
     * @param thing The object instance of the thing to be collected.
     * @see Bag
     */
    public void putInSack(Thing thing) {
        synchronized (commandQueue) {
            commandQueue.put("sackIt", thing);
        }
    }

    /**
     * Command to insert an object inside the agent Bag
     *
     * @param thingId The ID of the thing to be collected.
     * @see Bag
     */
    public void putInSack(int thingId) {
        synchronized (commandQueue) {
            commandQueue.put("sackIt", thingId);
        }
    }

    /**
     * Command to deliver the required jewels of a leaflet. The jewels are removed
     * form agent's bag and the leaflet payment is added to agent's score.
     *
     * @param leafletId The leaflet ID to be delivered.
     * @see Leaflet
     */
    public void deliverLeaflet(int leafletId) {
        synchronized (commandQueue) {
            commandQueue.put("deliver", leafletId);
        }
    }

    public void hide(int thingId) {
        synchronized (commandQueue) {
            commandQueue.put("hide", thingId);
        }
    }

    public void hide(Thing thing) {
        synchronized (commandQueue) {
            commandQueue.put("hide", thing);
        }
    }

    public void unhide(int thingId) {
        synchronized (commandQueue) {
            commandQueue.put("unhide", thingId);
        }
    }

    public void unhide(Thing thing) {
        synchronized (commandQueue) {
            commandQueue.put("unhide", thing);
        }
    }

    public void start() {
        synchronized (commandQueue) {
            commandQueue.put("start", null);
        }
    }

    public void refill() {
        synchronized (commandQueue) {
            commandQueue.put("refill", null);
        }
    }

    private void execMove(List<Double> params) {
        try {
            double targetVel = params.get(0);
            vel = Math.min(0.08, targetVel);
            double goalX = params.get(1);
            double goalY = params.get(2);

            goalX = (goalX > xLimit-0.1f) ? xLimit-0.1f : (goalX < 0.1f ? 0.1f : goalX);
            goalY = (goalY > yLimit-0.1f) ? yLimit-0.1f : (goalY < 0.1f ? 0.1f : goalY);
            double goalPitch = Math.atan2(goalY - pos.get(1), goalX - pos.get(0));

            List<Double> targetPos = Arrays.asList(new Double[]{goalX, goalY,  0.0});
            List<Double> targetOri = new ArrayList<>(ori);
            targetOri.set(2,  goalPitch);

            sim.callScriptFunction("move_agent", agentScript, targetPos, targetOri, targetVel);

            rotate = false;
        } catch (CborException ex) {
            Logger.getLogger(Creature.class.getName()).log(Level.SEVERE, null, ex);
        } catch (ArrayIndexOutOfBoundsException ex) {
            Logger.getLogger(Creature.class.getName()).log(Level.INFO, "Missed Move command return");
        }
    }

    private void execMoveForward(Double params) {
        try {
            double targetVel = Math.min(0.08,params);
            vel = targetVel;
            sim.callScriptFunction("move_forward", agentScript, targetVel);
            rotate = false;
        } catch (CborException ex) {
            Logger.getLogger(Creature.class.getName()).log(Level.SEVERE, null, ex);
        } catch (ArrayIndexOutOfBoundsException ex) {
            Logger.getLogger(Creature.class.getName()).log(Level.INFO, "Missed Move command return");
        }
    }

    private void execEatIt(Thing food) {
        try {
            if (food.isPresent()) {
                food.setToRemove();
                sim.callScriptFunction("increase_fuel", agentScript, food.energy());
            }

            rotate = false;
        } catch (CborException ex) {
            Logger.getLogger(Creature.class.getName()).log(Level.SEVERE, null, ex);
        } catch (ArrayIndexOutOfBoundsException ex) {
            Logger.getLogger(Creature.class.getName()).log(Level.INFO, "Missed Eat command return");
        }
    }

    private void execRotate(List<Object> params) {
        int dir = (int) params.get(0);
        double vel = (double) params.get(1);
        try {
            sim.callScriptFunction("rotate_agent", agentScript, dir, vel);
        } catch (CborException ex) {
            Logger.getLogger(Creature.class.getName()).log(Level.SEVERE, null, ex);
        } catch (ArrayIndexOutOfBoundsException ex) {
            Logger.getLogger(Creature.class.getName()).log(Level.INFO, "Missed Rotate command return");
        }
    }

    private void execStart() {
        try {
            sim.callScriptFunction("start_agent", agentScript);
            rotate = false;
        } catch (CborException ex) {
            Logger.getLogger(Creature.class.getName()).log(Level.SEVERE, null, ex);
        } catch (ArrayIndexOutOfBoundsException ex) {
            Logger.getLogger(Creature.class.getName()).log(Level.INFO, "Missed Stop command return");
        }

    }

    private void execStop() {
        try {
            sim.callScriptFunction("stop_agent", agentScript);
            rotate = false;
        } catch (CborException ex) {
            Logger.getLogger(Creature.class.getName()).log(Level.SEVERE, null, ex);
        } catch (ArrayIndexOutOfBoundsException ex) {
            Logger.getLogger(Creature.class.getName()).log(Level.INFO, "Missed Stop command return");
        }

    }

    private void execSackIt(Thing thing) {
            if (thing.isCollectable()) {
                thing.setToRemove();
                bag.insertItem(thing.thingType(), 1);
                for (int i = 0; i < Constants.NUM_LEAFLET_PER_AGENTS; i++) {
                    leaflets[i].updateProgress(bag);
                }
            }
    }

    private void execDeliver(int leafletId) {
        boolean deliverable = false;

        int pos = 0;
        for (int i = 0; i < Constants.NUM_LEAFLET_PER_AGENTS; i++) {
            if (leaflets[i].checkId(leafletId) && leaflets[i].isCompleted()) {
                pos = i;
                deliverable = true;
            }
        }

        if (deliverable) {
            score += leaflets[pos].getPayment();
            leaflets[pos].setDelivered(true);
            for (Entry<Constants.JewelTypes, Integer> requirement : leaflets[pos].getRequirements().entrySet()) {
                bag.removeItem(requirement.getKey(), requirement.getValue());
            }
            for (int i = 0; i < Constants.NUM_LEAFLET_PER_AGENTS; i++) {
                leaflets[i].updateProgress(bag);
            }
        } else {
            System.out.println("Not completed");
        }
    }

    private void execUnhide(Thing thing) {
        try {
            if (thing.isHidden()) {
                thing.unhide();
            }
        } catch (CborException ex) {
            Logger.getLogger(Creature.class.getName()).log(Level.SEVERE, null, ex);
        }
    }

    private void execHide(Thing thing) {
        try {
            if (!thing.isHidden()) {
                thing.hide();
            }
        } catch (CborException ex) {
            Logger.getLogger(Creature.class.getName()).log(Level.SEVERE, null, ex);
        }
    }

    public void execRefill() {
        try {
            sim.callScriptFunction("increase_fuel", agentScript, 1000 - fuel);
        } catch (CborException ex) {
            Logger.getLogger(Creature.class.getName()).log(Level.SEVERE, null, ex);
        } catch (ArrayIndexOutOfBoundsException ex) {
            Logger.getLogger(Creature.class.getName()).log(Level.INFO, "Missed Refill command return");
        }
    }

    public int getIndex(){
        return this.index;
    }

    public double getFuel() {
        return fuel;
    }

    public double getPitch() {
        return ori.get(2);
    }

    /**
     * @return A list containing two double values. First is the x coordinate and second the y coordinate of agent's position
     */
    public List<Double> getPos() { return pos;}
    public WorldPoint getPosition() {
        return new WorldPoint(pos.get(0), pos.get(1));
    }

    public double getX(){ return pos.get(0)*100; }
    public double getY(){ return pos.get(1)*100; }

    public double getX1() { return (pos.get(0) - 0.2)*100;}
    public double getX2() { return (pos.get(0) + 0.2)*100;}
    public double getY1() { return (pos.get(1) - 0.2)*100;}
    public double getY2() { return (pos.get(1) + 0.2)*100;}

    public double getSpeed(){
        return vel;
    }

    public List<Identifiable> getThingsInVision() {
        return thingsInVision;
    }

    public String getColor() {
        return color.getName();
    }

    public boolean isInOccupancyArea(double x, double y) {
        return Math.hypot(Math.abs(pos.get(0) - x),
                Math.abs(pos.get(1) - y))
                <= Constants.AGENT_OCCUPANCY_RADIUS;
    }

    public Bag getBag() {
        return bag;
    }

    public Leaflet[] getLeaflets() {
        return leaflets;
    }

    public List<Leaflet> getActiveLeaflets(){
        List<Leaflet> active = new ArrayList<>();
        for (Leaflet l : leaflets){
            if (!l.isDelivered())
                active.add(l);
        }
        return active;
    }

    public void generateNewLeaflets() {
        for (int i = 0; i < Constants.NUM_LEAFLET_PER_AGENTS; i++) {
            leaflets[i] = new Leaflet();
            leaflets[i].updateProgress(bag);
        }
    }

    public List<Double> getRelativePosition(List<Double> targetPos) {
        return Arrays.asList(
                targetPos.get(0) - pos.get(0),
                targetPos.get(1) - pos.get(1),
                targetPos.get(1) - pos.get(2)
        );
    }

    public boolean isIncluded(List<Object> handleList) {
        //The visible object detected by the camera is the sub-object
        //with the agent mesh, not the invisible one containing the
        //agent's script, thus the +1
        return handleList.contains(agentHandle+1);
    }

    public void setNPC(boolean NPC) {
        this.isNPC = NPC;
    }

    public void setRemove(boolean remove) {
        this.remove = remove;
    }

    public double calculateDistanceTo(Thing th){
        WorldPoint thPos = th.getCenterPosition();
        return thPos.distanceTo(getPosition());
    }

    public String getName() { return "Creature_" + getId();}

    public int getScore() { return score;}

    public int ifHasActiveLeaflet() {
        return getActiveLeaflets().isEmpty() ? 0 : 1;
    }
    
    public String getCameraImage() {
        return latestImageBase64;
    }

}
