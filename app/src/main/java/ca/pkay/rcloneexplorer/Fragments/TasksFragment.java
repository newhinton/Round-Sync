package ca.pkay.rcloneexplorer.Fragments;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Toast;

import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import ca.pkay.rcloneexplorer.Database.DatabaseHandler;
import ca.pkay.rcloneexplorer.R;
import ca.pkay.rcloneexplorer.RecyclerViewAdapters.TasksRecyclerViewAdapter;
import ca.pkay.rcloneexplorer.Activities.TaskActivity;

public class TasksFragment extends Fragment {

    private View fragmentView;
    private TasksRecyclerViewAdapter recyclerViewAdapter;

    public TasksFragment() {
        // Required empty public constructor
    }

    public static TasksFragment newInstance() {
        return new TasksFragment();
    }

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ((FragmentActivity) getContext()).setTitle(R.string.tasks);
        setHasOptionsMenu(false);
    }

    @Override
    public View onCreateView(LayoutInflater inflater, ViewGroup container, Bundle savedInstanceState) {

        View view = inflater.inflate(R.layout.fragment_tasks, container, false);
        fragmentView = view;
        populateTaskList(fragmentView);
        updateVisibilities(fragmentView);

        Intent intent = new Intent(view.getContext(), TaskActivity.class);
        view.findViewById(R.id.newTask).setOnClickListener(v -> {
            startActivity(intent);
        });
        view.findViewById(R.id.newTask_empty).setOnClickListener(v -> {
            startActivity(intent);
        });

        return view;
    }

    @Override
    public void onResume() {
        super.onResume();
        populateTaskList(fragmentView);
        updateVisibilities(fragmentView);
    }

    @Override
    public void onActivityResult(int requestCode, int resultCode, Intent resultData) {
        Activity activity = getActivity();
        Context context = getContext();

        if(activity==null){
            Toast.makeText(context, context.getResources().getString(R.string.importer_unknown_error), Toast.LENGTH_SHORT).show();
        }
    }

    private void updateVisibilities(View view){
        if (view == null) {
            return;
        }
        boolean isEmpty;
        if (recyclerViewAdapter != null) {
            isEmpty = recyclerViewAdapter.getItemCount() == 0;
        } else {
            DatabaseHandler dbHandler = new DatabaseHandler(view.getContext());
            isEmpty = dbHandler.getAllTasks().isEmpty();
        }
        if (!isEmpty) {
            view.findViewById(R.id.layout_error).setVisibility(View.GONE);
            view.findViewById(R.id.layout_tasklist).setVisibility(View.VISIBLE);
        } else {
            view.findViewById(R.id.layout_error).setVisibility(View.VISIBLE);
            view.findViewById(R.id.layout_tasklist).setVisibility(View.GONE);
        }
    }

    private void populateTaskList(View v){
        Context c = v.getContext();
        DatabaseHandler dbHandler = new DatabaseHandler(c);

        RecyclerView recyclerView =  v.findViewById(R.id.task_list);
        recyclerView.setLayoutManager(new LinearLayoutManager(c));

        recyclerViewAdapter = new TasksRecyclerViewAdapter(dbHandler.getAllTasks(), c);
        recyclerView.setAdapter(recyclerViewAdapter);
        recyclerViewAdapter.registerAdapterDataObserver(new RecyclerView.AdapterDataObserver() {
            @Override
            public void onChanged() {
                updateVisibilities(fragmentView);
            }

            @Override
            public void onItemRangeInserted(int positionStart, int itemCount) {
                updateVisibilities(fragmentView);
            }

            @Override
            public void onItemRangeRemoved(int positionStart, int itemCount) {
                updateVisibilities(fragmentView);
            }
        });
    }
}
