INSERT INTO t_portal_application (id,create_by,create_time,app_code,app_name,description,enabled,icon,open_mode,
    recommended,route_path,sort_order,required_permission,presentation_mode,native_feature_code)
SELECT 'workflow-application','SYSTEM',now(),'workflow','流程待办','查看、认领和审批流程待办',
    true,'Tickets','INTERNAL',false,'/portal/tasks',20,'workflow:instance:view','NATIVE','WORKFLOW_TASKS'
WHERE NOT EXISTS (SELECT 1 FROM t_portal_application WHERE route_path='/portal/tasks' OR app_code='workflow');
