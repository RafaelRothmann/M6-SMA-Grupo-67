import java.util.*;

public class Main {
    static final long SEED = 12345L;
    static final int MAX_RANDOMS = 100000;

    enum EventType {
        DEPARTURE,
        EXTERNAL_ARRIVAL
    }

    static class Route {
        final String to;
        final double probability;

        Route(String to, double probability) {
            this.to = to;
            this.probability = probability;
        }
    }

    static class QueueNode {
        final String id;
        final int servers;
        final int capacity;
        final double serviceMin;
        final double serviceMax;
        final Double arrivalMin;
        final Double arrivalMax;
        final List<Route> routes;

        int busyServers = 0;
        int customers = 0;
        int losses = 0;
        double[] timeInState;
        double lastEventTime = 0.0;

        QueueNode(String id, int servers, int capacity,
                  double serviceMin, double serviceMax,
                  Double arrivalMin, Double arrivalMax,
                  List<Route> routes) {
            this.id = id;
            this.servers = servers;
            this.capacity = capacity;
            this.serviceMin = serviceMin;
            this.serviceMax = serviceMax;
            this.arrivalMin = arrivalMin;
            this.arrivalMax = arrivalMax;
            this.routes = routes;
            this.timeInState = new double[capacity + 1];
        }
    }

    static class Event implements Comparable<Event> {
        final double time;
        final EventType type;
        final String queueId;
        final long sequence;

        Event(double time, EventType type, String queueId, long sequence) {
            this.time = time;
            this.type = type;
            this.queueId = queueId;
            this.sequence = sequence;
        }

        @Override
        public int compareTo(Event other) {
            int byTime = Double.compare(this.time, other.time);
            if (byTime != 0) return byTime;
            int byType = Integer.compare(this.type.ordinal(), other.type.ordinal());
            if (byType != 0) return byType;
            return Long.compare(this.sequence, other.sequence);
        }
    }

    static class Simulator {
        final Map<String, QueueNode> queues = new LinkedHashMap<>();
        final PriorityQueue<Event> futureEvents = new PriorityQueue<>();
        final Random rng = new Random(SEED);

        long sequence = 0;
        int randomsUsed = 0;
        double clock = 0.0;
        boolean stop = false;

        void addQueue(QueueNode queue) {
            queues.put(queue.id, queue);
        }

        void schedule(double time, EventType type, String queueId) {
            futureEvents.add(new Event(time, type, queueId, sequence++));
        }

        double uniform(double a, double b) {
            double x = rng.nextDouble();
            randomsUsed++;
            if (randomsUsed >= MAX_RANDOMS) {
                stop = true;
            }
            return a + ((b - a) * x);
        }

        void updateStateTime(QueueNode q, double now) {
            double dt = now - q.lastEventTime;
            q.timeInState[q.customers] += dt;
            q.lastEventTime = now;
        }

        void startServiceIfPossible(QueueNode q, double now) {
            while (!stop && q.busyServers < q.servers && q.customers > q.busyServers) {
                q.busyServers++;
                double serviceTime = uniform(q.serviceMin, q.serviceMax);
                schedule(now + serviceTime, EventType.DEPARTURE, q.id);
            }
        }

        void internalArrival(QueueNode q, double now) {
            updateStateTime(q, now);
            if (q.customers < q.capacity) {
                q.customers++;
                startServiceIfPossible(q, now);
            } else {
                q.losses++;
            }
        }

        void externalArrival(QueueNode q, double now) {
            internalArrival(q, now);
            if (!stop) {
                double interArrival = uniform(q.arrivalMin, q.arrivalMax);
                schedule(now + interArrival, EventType.EXTERNAL_ARRIVAL, q.id);
            }
        }

        String chooseRoute(QueueNode q) {
            if (q.routes == null || q.routes.isEmpty()) return null;
            if (q.routes.size() == 1) return q.routes.get(0).to;

            double r = uniform(0.0, 1.0);
            double acc = 0.0;
            for (Route route : q.routes) {
                acc += route.probability;
                if (r <= acc) return route.to;
            }
            return q.routes.get(q.routes.size() - 1).to;
        }

        void run(double firstArrivalTime, String entryQueueId) {
            schedule(firstArrivalTime, EventType.EXTERNAL_ARRIVAL, entryQueueId);

            while (!futureEvents.isEmpty() && !stop) {
                Event e = futureEvents.poll();
                clock = e.time;
                QueueNode q = queues.get(e.queueId);

                if (e.type == EventType.EXTERNAL_ARRIVAL) {
                    externalArrival(q, clock);
                } else {
                    updateStateTime(q, clock);
                    q.customers--;
                    q.busyServers--;
                    startServiceIfPossible(q, clock);
                    if (stop) break;

                    String next = chooseRoute(q);
                    if (!stop && next != null && !next.equalsIgnoreCase("EXIT")) {
                        QueueNode nextQueue = queues.get(next);
                        internalArrival(nextQueue, clock);
                    }
                }
            }

            for (QueueNode q : queues.values()) {
                updateStateTime(q, clock);
            }
        }

        void printResults() {
            System.out.printf(Locale.US, "Tempo global da simulacao: %.12f%n", clock);
            System.out.println("Aleatorios usados: " + randomsUsed);
            System.out.println("Semente utilizada: " + SEED);
            System.out.println();

            for (QueueNode q : queues.values()) {
                System.out.println("Fila " + q.id);
                double avg = 0.0;
                for (int i = 0; i < q.timeInState.length; i++) {
                    double prob = q.timeInState[i] / clock;
                    avg += i * prob;
                    System.out.printf(Locale.US,
                            "Estado %d -> tempo acumulado = %.12f | probabilidade = %.12f%n",
                            i, q.timeInState[i], prob);
                }
                System.out.println("Perdas: " + q.losses);
                System.out.printf(Locale.US, "Populacao media: %.12f%n", avg);
                System.out.println();
            }
        }
    }

    public static void main(String[] args) {
        Simulator simulator = new Simulator();

        QueueNode q1 = new QueueNode(
                "Q1",
                2,
                3,
                3.0,
                4.0,
                1.0,
                4.0,
                List.of(new Route("Q2", 1.0))
        );

        QueueNode q2 = new QueueNode(
                "Q2",
                1,
                5,
                2.0,
                3.0,
                null,
                null,
                List.of(new Route("EXIT", 1.0))
        );

        simulator.addQueue(q1);
        simulator.addQueue(q2);

        simulator.run(1.5, "Q1");
        simulator.printResults();
    }
}