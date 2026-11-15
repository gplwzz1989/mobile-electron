#ifndef NODE_BRIDGE_H_
#define NODE_BRIDGE_H_

typedef void (*node_bridge_cb)(const char* channelName, const char* message);
void node_register_bridge_cb(node_bridge_cb cb);
void node_bridge_notify(const char* channelName, const char *message);
void node_register_data_dir_path(const char* path);

#endif // NODE_BRIDGE_H_
